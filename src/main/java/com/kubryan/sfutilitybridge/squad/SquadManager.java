package com.kubryan.sfutilitybridge.squad;

import com.kubryan.sfutilitybridge.service.ServiceResult;
import com.kubryan.sfutilitybridge.squad.SquadModels.Squad;
import com.kubryan.sfutilitybridge.squad.SquadModels.SquadInvite;
import com.kubryan.sfutilitybridge.squad.SquadModels.SquadLink;
import com.kubryan.sfutilitybridge.squad.SquadModels.SquadMember;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.LongSupplier;

/**
 * 統一小隊核心業務邏輯與記憶體快取（實作 {@link SquadAccessService}）。
 * <p>
 * 支援傳入 {@code repository = null} 供純 Java JUnit 5 單元測試驗證所有規則與級聯清理。
 */
public final class SquadManager implements SquadAccessService {

    private final SquadConfig config;
    @Nullable
    private SquadRepository repository;
    private volatile boolean dbReady = true;
    private final LongSupplier clockMs;
    private final Runnable onInvalidate;

    // 讀取熱路徑使用 ConcurrentHashMap 快取
    private final Map<UUID, Squad> squadsById = new ConcurrentHashMap<>();
    private final Map<UUID, Map<UUID, SquadMember>> membersBySquad = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> primarySquadByPlayer = new ConcurrentHashMap<>();
    private final Map<UUID, SquadInvite> invitesById = new ConcurrentHashMap<>();
    private final Map<UUID, CopyOnWriteArrayList<SquadLink>> linksBySquad = new ConcurrentHashMap<>();
    private final Map<SquadLinkModule, Map<String, CopyOnWriteArrayList<SquadLink>>> linksByResource =
            new EnumMap<>(SquadLinkModule.class);

    // 暫存互動狀態
    private final Set<UUID> squadChatModePlayers = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> lastInviteSentAtMs = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastChatSentAtMs = new ConcurrentHashMap<>();

    public SquadManager(SquadConfig config, @Nullable SquadRepository repository) {
        this(config, repository, System::currentTimeMillis, () -> {});
    }

    public SquadManager(
            SquadConfig config,
            @Nullable SquadRepository repository,
            LongSupplier clockMs,
            Runnable onInvalidate
    ) {
        this.config = Objects.requireNonNull(config, "config");
        this.repository = repository;
        this.clockMs = Objects.requireNonNull(clockMs, "clockMs");
        this.onInvalidate = (onInvalidate != null) ? onInvalidate : () -> {};
        for (SquadLinkModule m : SquadLinkModule.values()) {
            linksByResource.put(m, new ConcurrentHashMap<>());
        }
    }

    public synchronized void attachRepository(@Nullable SquadRepository repository, boolean ready) {
        this.repository = repository;
        this.dbReady = ready;
    }

    public synchronized void loadFromRepository() {
        clearCaches();
        if (repository == null || !dbReady) {
            return;
        }
        SquadRepository.Snapshot snap = repository.loadAll(clockMs.getAsLong());
        for (Squad s : snap.squads()) {
            squadsById.put(s.squadId(), s);
            membersBySquad.put(s.squadId(), new ConcurrentHashMap<>());
            linksBySquad.put(s.squadId(), new CopyOnWriteArrayList<>());
        }
        for (SquadMember m : snap.members()) {
            Map<UUID, SquadMember> map = membersBySquad.get(m.squadId());
            if (map != null) {
                map.put(m.playerUuid(), m);
                primarySquadByPlayer.putIfAbsent(m.playerUuid(), m.squadId());
            }
        }
        long now = clockMs.getAsLong();
        for (SquadInvite inv : snap.invites()) {
            if (!inv.isExpired(now) && squadsById.containsKey(inv.squadId())) {
                invitesById.put(inv.inviteId(), inv);
            }
        }
        for (SquadLink link : snap.links()) {
            if (squadsById.containsKey(link.squadId())) {
                indexLink(link);
            }
        }
        onInvalidate.run();
    }

    public synchronized void clearCaches() {
        squadsById.clear();
        membersBySquad.clear();
        primarySquadByPlayer.clear();
        invitesById.clear();
        linksBySquad.clear();
        for (SquadLinkModule m : SquadLinkModule.values()) {
            linksByResource.get(m).clear();
        }
        squadChatModePlayers.clear();
        lastInviteSentAtMs.clear();
        lastChatSentAtMs.clear();
    }

    public void clearPlayerVolatileState(UUID playerUuid) {
        if (playerUuid == null) {
            return;
        }
        squadChatModePlayers.remove(playerUuid);
        lastChatSentAtMs.remove(playerUuid);
        lastInviteSentAtMs.remove(playerUuid);
    }

    public SquadConfig getConfig() {
        return config;
    }

    @Override
    public boolean isEnabled() {
        return config.isEnabled() && dbReady;
    }

    public boolean isModuleIntegrationEnabled(SquadLinkModule module) {
        if (!isEnabled() || module == null) {
            return false;
        }
        return switch (module) {
            case LAND -> config.isLandAutoTrust();
            case WAYPOINT -> config.isWaypointAutoShare();
            case PORTAL -> config.isPortalSquadTier();
        };
    }

    @Override
    public Optional<UUID> getPrimarySquadId(UUID playerUuid) {
        if (!isEnabled() || playerUuid == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(primarySquadByPlayer.get(playerUuid));
    }

    @Override
    public boolean isSameSquad(UUID playerA, UUID playerB) {
        if (!isEnabled() || playerA == null || playerB == null) {
            return false;
        }
        if (playerA.equals(playerB)) {
            return true;
        }
        UUID sqA = primarySquadByPlayer.get(playerA);
        return sqA != null && sqA.equals(primarySquadByPlayer.get(playerB));
    }

    @Override
    public boolean hasResourceAccess(SquadLinkModule module, String resourceId, UUID playerUuid) {
        return getResourceGrantLevel(module, resourceId, playerUuid).isPresent();
    }

    @Override
    public Optional<String> getResourceGrantLevel(SquadLinkModule module, String resourceId, UUID playerUuid) {
        if (!isModuleIntegrationEnabled(module) || resourceId == null || playerUuid == null) {
            return Optional.empty();
        }
        UUID playerSquadId = primarySquadByPlayer.get(playerUuid);
        if (playerSquadId == null) {
            return Optional.empty();
        }
        List<SquadLink> links = linksByResource.get(module).get(resourceId);
        if (links == null || links.isEmpty()) {
            return Optional.empty();
        }
        for (SquadLink link : links) {
            if (link.squadId().equals(playerSquadId)) {
                return Optional.of(link.grantLevel());
            }
        }
        return Optional.empty();
    }

    @Override
    public Optional<String> getOwnLinkGrantLevel(SquadLinkModule module, String resourceId, UUID ownerUuid) {
        if (!isModuleIntegrationEnabled(module) || resourceId == null || ownerUuid == null) {
            return Optional.empty();
        }
        UUID squadId = primarySquadByPlayer.get(ownerUuid);
        if (squadId == null) {
            return Optional.empty();
        }
        List<SquadLink> links = linksByResource.get(module).get(resourceId);
        if (links == null || links.isEmpty()) {
            return Optional.empty();
        }
        for (SquadLink link : links) {
            if (link.squadId().equals(squadId) && link.linkedBy().equals(ownerUuid)) {
                return Optional.of(link.grantLevel());
            }
        }
        return Optional.empty();
    }

    @Override
    public List<SquadLink> listSquadLinks(UUID playerUuid, SquadLinkModule module) {
        if (!isModuleIntegrationEnabled(module) || playerUuid == null) {
            return List.of();
        }
        UUID squadId = primarySquadByPlayer.get(playerUuid);
        if (squadId == null) {
            return List.of();
        }
        List<SquadLink> all = linksBySquad.get(squadId);
        if (all == null || all.isEmpty()) {
            return List.of();
        }
        List<SquadLink> filtered = new ArrayList<>();
        for (SquadLink link : all) {
            if (link.moduleType() == module) {
                filtered.add(link);
            }
        }
        return Collections.unmodifiableList(filtered);
    }

    public Optional<Squad> getSquad(UUID squadId) {
        return squadId == null ? Optional.empty() : Optional.ofNullable(squadsById.get(squadId));
    }

    public Optional<Squad> getPlayerSquad(UUID playerUuid) {
        if (playerUuid == null) {
            return Optional.empty();
        }
        UUID id = primarySquadByPlayer.get(playerUuid);
        return id == null ? Optional.empty() : Optional.ofNullable(squadsById.get(id));
    }

    public Optional<SquadMember> getMember(UUID squadId, UUID playerUuid) {
        if (squadId == null || playerUuid == null) {
            return Optional.empty();
        }
        Map<UUID, SquadMember> map = membersBySquad.get(squadId);
        return map == null ? Optional.empty() : Optional.ofNullable(map.get(playerUuid));
    }

    public List<SquadMember> getMembers(UUID squadId) {
        if (squadId == null) {
            return List.of();
        }
        Map<UUID, SquadMember> map = membersBySquad.get(squadId);
        if (map == null || map.isEmpty()) {
            return List.of();
        }
        List<SquadMember> list = new ArrayList<>(map.values());
        list.sort(Comparator.comparingInt((SquadMember m) -> m.role().ordinal())
                .thenComparingLong(SquadMember::joinedAt));
        return Collections.unmodifiableList(list);
    }

    public List<SquadInvite> getPendingInvitesFor(UUID targetUuid) {
        purgeExpiredInvites();
        if (targetUuid == null) {
            return List.of();
        }
        List<SquadInvite> list = new ArrayList<>();
        for (SquadInvite inv : invitesById.values()) {
            if (inv.targetUuid().equals(targetUuid)) {
                list.add(inv);
            }
        }
        list.sort(Comparator.comparingLong(SquadInvite::createdAt).reversed());
        return Collections.unmodifiableList(list);
    }

    public Optional<SquadInvite> getLatestInviteFor(UUID targetUuid) {
        List<SquadInvite> list = getPendingInvitesFor(targetUuid);
        return list.isEmpty() ? Optional.empty() : Optional.of(list.get(0));
    }

    public boolean isInSquadChatMode(UUID playerUuid) {
        return isEnabled() && playerUuid != null && squadChatModePlayers.contains(playerUuid);
    }

    public boolean toggleSquadChatMode(UUID playerUuid) {
        if (playerUuid == null || !isEnabled() || !primarySquadByPlayer.containsKey(playerUuid)) {
            squadChatModePlayers.remove(playerUuid);
            return false;
        }
        if (squadChatModePlayers.contains(playerUuid)) {
            squadChatModePlayers.remove(playerUuid);
            return false;
        }
        squadChatModePlayers.add(playerUuid);
        return true;
    }

    public void setSquadChatMode(UUID playerUuid, boolean enabled) {
        if (playerUuid == null) {
            return;
        }
        if (enabled && isEnabled() && primarySquadByPlayer.containsKey(playerUuid)) {
            squadChatModePlayers.add(playerUuid);
        } else {
            squadChatModePlayers.remove(playerUuid);
        }
    }

    public long checkChatCooldownRemainingMs(UUID playerUuid) {
        long cooldown = config.getChatCooldownMs();
        if (cooldown <= 0L || playerUuid == null) {
            return 0L;
        }
        Long last = lastChatSentAtMs.get(playerUuid);
        long now = clockMs.getAsLong();
        if (last != null && (now - last) < cooldown) {
            return cooldown - (now - last);
        }
        lastChatSentAtMs.put(playerUuid, now);
        return 0L;
    }

    public synchronized ServiceResult createSquad(UUID ownerUuid, String rawName) {
        if (!isEnabled()) {
            return disabledResult();
        }
        if (primarySquadByPlayer.containsKey(ownerUuid)) {
            return ServiceResult.fail("squad.already-in-squad", "&c你目前已經在一支小隊中，請先退出或解散後再建立新小隊。");
        }
        String nameError = SquadModels.validateName(rawName, config.getMinNameLength(), config.getMaxNameLength());
        if (nameError != null) {
            return ServiceResult.fail("squad.invalid-name", "&c" + nameError);
        }
        String name = rawName.trim();
        long now = clockMs.getAsLong();
        UUID squadId = UUID.randomUUID();
        Squad squad = new Squad(squadId, name, ownerUuid, null, "AQUA", now, now);
        SquadMember ownerMember = new SquadMember(squadId, ownerUuid, SquadRole.OWNER, true, now);

        if (repository != null) {
            repository.createSquadWithOwner(squad, ownerMember);
        }

        squadsById.put(squadId, squad);
        Map<UUID, SquadMember> memberMap = new ConcurrentHashMap<>();
        memberMap.put(ownerUuid, ownerMember);
        membersBySquad.put(squadId, memberMap);
        linksBySquad.put(squadId, new CopyOnWriteArrayList<>());
        primarySquadByPlayer.put(ownerUuid, squadId);
        onInvalidate.run();
        return ServiceResult.ok("squad.created", "&a已建立小隊「&b" + name + "&a」！你目前為隊長。");
    }

    public synchronized ServiceResult renameSquad(UUID actorUuid, String rawName) {
        if (!isEnabled()) {
            return disabledResult();
        }
        Squad squad = getPlayerSquad(actorUuid).orElse(null);
        if (squad == null) {
            return notInSquadResult();
        }
        SquadMember actor = getMember(squad.squadId(), actorUuid).orElse(null);
        if (actor == null || !actor.role().canEditMeta()) {
            return ServiceResult.fail("squad.no-perm-meta", "&c只有隊長可以修改小隊名稱。");
        }
        String nameError = SquadModels.validateName(rawName, config.getMinNameLength(), config.getMaxNameLength());
        if (nameError != null) {
            return ServiceResult.fail("squad.invalid-name", "&c" + nameError);
        }
        Squad updated = new Squad(squad.squadId(), rawName.trim(), squad.ownerUuid(), squad.tag(),
                squad.color(), squad.createdAt(), clockMs.getAsLong());
        if (repository != null) {
            repository.updateSquadMeta(updated);
        }
        squadsById.put(updated.squadId(), updated);
        return ServiceResult.ok("squad.renamed", "&a已將小隊名稱更新為「" + updated.colorCode() + updated.name() + "&a」。");
    }

    public synchronized ServiceResult setTag(UUID actorUuid, @Nullable String rawTag) {
        if (!isEnabled()) {
            return disabledResult();
        }
        Squad squad = getPlayerSquad(actorUuid).orElse(null);
        if (squad == null) {
            return notInSquadResult();
        }
        SquadMember actor = getMember(squad.squadId(), actorUuid).orElse(null);
        if (actor == null || !actor.role().canEditMeta()) {
            return ServiceResult.fail("squad.no-perm-meta", "&c只有隊長可以修改小隊標籤。");
        }
        String cleaned = SquadModels.normalizeOptionalTag(rawTag);
        if (cleaned != null) {
            String err = SquadModels.validateTag(cleaned, config.getMaxTagLength());
            if (err != null) {
                return ServiceResult.fail("squad.invalid-tag", "&c" + err);
            }
        }
        Squad updated = new Squad(squad.squadId(), squad.name(), squad.ownerUuid(), cleaned,
                squad.color(), squad.createdAt(), clockMs.getAsLong());
        if (repository != null) {
            repository.updateSquadMeta(updated);
        }
        squadsById.put(updated.squadId(), updated);
        return ServiceResult.ok("squad.tag-updated",
                cleaned == null ? "&e已清除小隊短標籤。" : "&a已將小隊標籤設為 &8[" + updated.colorCode() + cleaned + "&8]&a。");
    }

    public synchronized ServiceResult setColor(UUID actorUuid, String rawColor) {
        if (!isEnabled()) {
            return disabledResult();
        }
        Squad squad = getPlayerSquad(actorUuid).orElse(null);
        if (squad == null) {
            return notInSquadResult();
        }
        SquadMember actor = getMember(squad.squadId(), actorUuid).orElse(null);
        if (actor == null || !actor.role().canEditMeta()) {
            return ServiceResult.fail("squad.no-perm-meta", "&c只有隊長可以修改小隊顏色。");
        }
        String normalized = SquadModels.normalizeColor(rawColor);
        Squad updated = new Squad(squad.squadId(), squad.name(), squad.ownerUuid(), squad.tag(),
                normalized, squad.createdAt(), clockMs.getAsLong());
        if (repository != null) {
            repository.updateSquadMeta(updated);
        }
        squadsById.put(updated.squadId(), updated);
        return ServiceResult.ok("squad.color-updated",
                "&a已將小隊代表色設為 " + updated.colorCode() + SquadModels.colorDisplayName(normalized) + "&a。");
    }

    public synchronized ServiceResult invitePlayer(UUID inviterUuid, UUID targetUuid, String targetDisplayName) {
        if (!isEnabled()) {
            return disabledResult();
        }
        purgeExpiredInvites();
        if (inviterUuid.equals(targetUuid)) {
            return ServiceResult.fail("squad.invite-self", "&c你不能邀請自己。");
        }
        Squad squad = getPlayerSquad(inviterUuid).orElse(null);
        if (squad == null) {
            return notInSquadResult();
        }
        SquadMember inviter = getMember(squad.squadId(), inviterUuid).orElse(null);
        if (inviter == null || !inviter.role().canInvite()) {
            return ServiceResult.fail("squad.no-perm-invite", "&c只有隊長與幹部可以邀請新成員。");
        }
        Map<UUID, SquadMember> members = membersBySquad.getOrDefault(squad.squadId(), Map.of());
        if (members.size() >= config.getMaxMembers()) {
            return ServiceResult.fail("squad.full", "&c小隊已達人數上限（" + config.getMaxMembers() + " 人）。");
        }
        if (members.containsKey(targetUuid)) {
            return ServiceResult.fail("squad.target-already-member", "&e" + targetDisplayName + " 已經是你的隊友了。");
        }
        if (primarySquadByPlayer.containsKey(targetUuid)) {
            return ServiceResult.fail("squad.target-in-other-squad", "&e" + targetDisplayName + " 目前已在其他小隊中。");
        }

        long now = clockMs.getAsLong();
        int cooldownSec = config.getInviteCooldownSeconds();
        if (cooldownSec > 0) {
            Long last = lastInviteSentAtMs.get(inviterUuid);
            if (last != null && (now - last) < cooldownSec * 1000L) {
                long wait = Math.max(1L, ((cooldownSec * 1000L) - (now - last) + 999L) / 1000L);
                return ServiceResult.onCooldown(wait);
            }
        }

        UUID inviteId = UUID.randomUUID();
        long expiresAt = now + config.getInviteExpireSeconds() * 1000L;
        SquadInvite invite = new SquadInvite(inviteId, squad.squadId(), inviterUuid, targetUuid, now, expiresAt);
        if (repository != null) {
            repository.upsertInvite(invite);
        }
        invitesById.values().removeIf(i -> i.squadId().equals(squad.squadId()) && i.targetUuid().equals(targetUuid));
        invitesById.put(inviteId, invite);
        lastInviteSentAtMs.put(inviterUuid, now);
        return ServiceResult.ok("squad.invite-sent",
                "&a已向 &f" + targetDisplayName + " &a發送小隊邀請（&e" + config.getInviteExpireSeconds() + " &a秒內有效）。");
    }

    public synchronized ServiceResult acceptInvite(UUID targetUuid, @Nullable UUID inviteIdOrNull) {
        if (!isEnabled()) {
            return disabledResult();
        }
        purgeExpiredInvites();
        if (primarySquadByPlayer.containsKey(targetUuid)) {
            return ServiceResult.fail("squad.already-in-squad", "&c你目前已在一支小隊中，無法接受新的邀請。");
        }
        SquadInvite invite = (inviteIdOrNull != null)
                ? invitesById.get(inviteIdOrNull)
                : getLatestInviteFor(targetUuid).orElse(null);
        if (invite == null || !invite.targetUuid().equals(targetUuid)) {
            return ServiceResult.fail("squad.no-invite", "&e目前沒有待處理的小隊邀請或邀請已過期。");
        }
        if (invite.isExpired(clockMs.getAsLong())) {
            invitesById.remove(invite.inviteId());
            if (repository != null) {
                repository.deleteInvite(invite.inviteId());
            }
            return ServiceResult.fail("squad.invite-expired", "&e這筆小隊邀請已過期。");
        }
        Squad squad = squadsById.get(invite.squadId());
        Map<UUID, SquadMember> members = membersBySquad.get(invite.squadId());
        if (squad == null || members == null) {
            invitesById.remove(invite.inviteId());
            if (repository != null) {
                repository.deleteInvite(invite.inviteId());
            }
            return ServiceResult.fail("squad.disbanded-before-accept", "&e該小隊已解散。");
        }
        if (members.size() >= config.getMaxMembers()) {
            return ServiceResult.fail("squad.full", "&c該小隊已達人數上限（" + config.getMaxMembers() + " 人）。");
        }

        SquadMember newMember = new SquadMember(squad.squadId(), targetUuid, SquadRole.MEMBER, true, clockMs.getAsLong());
        if (repository != null) {
            repository.acceptInviteTransaction(invite.inviteId(), newMember);
        }
        invitesById.remove(invite.inviteId());
        members.put(targetUuid, newMember);
        primarySquadByPlayer.put(targetUuid, squad.squadId());
        onInvalidate.run();
        return ServiceResult.ok("squad.joined",
                "&a已加入小隊「" + squad.colorCode() + squad.name() + "&a」！提醒：資源授權需由擁有者各自開啟。");
    }

    public synchronized ServiceResult declineInvite(UUID targetUuid, @Nullable UUID inviteIdOrNull) {
        if (!isEnabled()) {
            return disabledResult();
        }
        purgeExpiredInvites();
        SquadInvite invite = (inviteIdOrNull != null)
                ? invitesById.get(inviteIdOrNull)
                : getLatestInviteFor(targetUuid).orElse(null);
        if (invite == null || !invite.targetUuid().equals(targetUuid)) {
            return ServiceResult.fail("squad.no-invite", "&e目前沒有待處理的小隊邀請。");
        }
        if (repository != null) {
            repository.deleteInvite(invite.inviteId());
        }
        invitesById.remove(invite.inviteId());
        return ServiceResult.ok("squad.invite-declined", "&e已拒絕該筆小隊邀請。");
    }

    public synchronized ServiceResult leaveSquad(UUID playerUuid) {
        if (!isEnabled()) {
            return disabledResult();
        }
        Squad squad = getPlayerSquad(playerUuid).orElse(null);
        if (squad == null) {
            return notInSquadResult();
        }
        SquadMember member = getMember(squad.squadId(), playerUuid).orElse(null);
        if (member == null) {
            return notInSquadResult();
        }
        if (!member.role().canLeaveDirectly()) {
            return ServiceResult.fail("squad.owner-cannot-leave",
                    "&c隊長無法直接退隊，請先透過 &e/sq transfer <成員> &c轉讓隊長，或執行 &c/sq disband &c解散小隊。");
        }
        removeMemberInternal(squad.squadId(), playerUuid);
        return ServiceResult.ok("squad.left",
                "&e已退出小隊「" + squad.colorCode() + squad.name() + "&e」，你個人綁定的資源已自動解除授權。");
    }

    public synchronized ServiceResult kickMember(UUID actorUuid, UUID targetUuid, String targetDisplayName) {
        if (!isEnabled()) {
            return disabledResult();
        }
        if (actorUuid.equals(targetUuid)) {
            return ServiceResult.fail("squad.kick-self", "&c不能踢出自己，請使用退隊指令。");
        }
        Squad squad = getPlayerSquad(actorUuid).orElse(null);
        if (squad == null) {
            return notInSquadResult();
        }
        SquadMember actor = getMember(squad.squadId(), actorUuid).orElse(null);
        SquadMember target = getMember(squad.squadId(), targetUuid).orElse(null);
        if (target == null) {
            return ServiceResult.fail("squad.target-not-member", "&e" + targetDisplayName + " 不在你的小隊中。");
        }
        if (actor == null || !actor.role().canKick(target.role())) {
            return ServiceResult.fail("squad.no-perm-kick", "&c你沒有權限踢出「" + target.role().displayName() + "」。");
        }
        removeMemberInternal(squad.squadId(), targetUuid);
        return ServiceResult.ok("squad.kicked",
                "&e已將 &f" + targetDisplayName + " &e踢出小隊，其個人綁定的資源已即時解除授權。");
    }

    public synchronized ServiceResult promoteMember(UUID actorUuid, UUID targetUuid, String targetDisplayName) {
        if (!isEnabled()) {
            return disabledResult();
        }
        Squad squad = getPlayerSquad(actorUuid).orElse(null);
        if (squad == null) {
            return notInSquadResult();
        }
        SquadMember actor = getMember(squad.squadId(), actorUuid).orElse(null);
        if (actor == null || !actor.role().canManageRoles()) {
            return ServiceResult.fail("squad.no-perm-role", "&c只有隊長可以調整職位。");
        }
        SquadMember target = getMember(squad.squadId(), targetUuid).orElse(null);
        if (target == null) {
            return ServiceResult.fail("squad.target-not-member", "&e" + targetDisplayName + " 不在你的小隊中。");
        }
        if (target.role() != SquadRole.MEMBER) {
            return ServiceResult.fail("squad.already-officer", "&e" + targetDisplayName + " 已經是「" + target.role().displayName() + "」。");
        }
        if (repository != null) {
            repository.updateMemberRole(squad.squadId(), targetUuid, SquadRole.OFFICER);
        }
        membersBySquad.get(squad.squadId()).put(targetUuid,
                new SquadMember(squad.squadId(), targetUuid, SquadRole.OFFICER, target.notifyEnabled(), target.joinedAt()));
        return ServiceResult.ok("squad.promoted", "&a已將 &f" + targetDisplayName + " &a升職為 &b幹部&a。");
    }

    public synchronized ServiceResult demoteMember(UUID actorUuid, UUID targetUuid, String targetDisplayName) {
        if (!isEnabled()) {
            return disabledResult();
        }
        Squad squad = getPlayerSquad(actorUuid).orElse(null);
        if (squad == null) {
            return notInSquadResult();
        }
        SquadMember actor = getMember(squad.squadId(), actorUuid).orElse(null);
        if (actor == null || !actor.role().canManageRoles()) {
            return ServiceResult.fail("squad.no-perm-role", "&c只有隊長可以調整職位。");
        }
        SquadMember target = getMember(squad.squadId(), targetUuid).orElse(null);
        if (target == null) {
            return ServiceResult.fail("squad.target-not-member", "&e" + targetDisplayName + " 不在你的小隊中。");
        }
        if (target.role() != SquadRole.OFFICER) {
            return ServiceResult.fail("squad.not-officer", "&e" + targetDisplayName + " 目前不是幹部。");
        }
        if (repository != null) {
            repository.updateMemberRole(squad.squadId(), targetUuid, SquadRole.MEMBER);
        }
        membersBySquad.get(squad.squadId()).put(targetUuid,
                new SquadMember(squad.squadId(), targetUuid, SquadRole.MEMBER, target.notifyEnabled(), target.joinedAt()));
        return ServiceResult.ok("squad.demoted", "&e已將 &f" + targetDisplayName + " &e降職為 &7隊員&e。");
    }

    public synchronized ServiceResult transferOwner(UUID actorUuid, UUID targetUuid, String targetDisplayName) {
        if (!isEnabled()) {
            return disabledResult();
        }
        if (actorUuid.equals(targetUuid)) {
            return ServiceResult.fail("squad.transfer-self", "&e你已經是隊長了。");
        }
        Squad squad = getPlayerSquad(actorUuid).orElse(null);
        if (squad == null) {
            return notInSquadResult();
        }
        SquadMember actor = getMember(squad.squadId(), actorUuid).orElse(null);
        if (actor == null || !actor.role().canTransfer()) {
            return ServiceResult.fail("squad.no-perm-transfer", "&c只有隊長可以轉讓隊長職位。");
        }
        SquadMember target = getMember(squad.squadId(), targetUuid).orElse(null);
        if (target == null) {
            return ServiceResult.fail("squad.target-not-member", "&e" + targetDisplayName + " 不在你的小隊中。");
        }
        long now = clockMs.getAsLong();
        if (repository != null) {
            repository.transferOwnerTransaction(squad.squadId(), actorUuid, targetUuid, now);
        }
        Squad updated = new Squad(squad.squadId(), squad.name(), targetUuid, squad.tag(),
                squad.color(), squad.createdAt(), now);
        squadsById.put(updated.squadId(), updated);
        Map<UUID, SquadMember> map = membersBySquad.get(squad.squadId());
        map.put(actorUuid, new SquadMember(squad.squadId(), actorUuid, SquadRole.OFFICER, actor.notifyEnabled(), actor.joinedAt()));
        map.put(targetUuid, new SquadMember(squad.squadId(), targetUuid, SquadRole.OWNER, target.notifyEnabled(), target.joinedAt()));
        return ServiceResult.ok("squad.transferred",
                "&a已將隊長轉讓給 &f" + targetDisplayName + "&a，你目前轉為 &b幹部&a。");
    }

    public synchronized ServiceResult disbandSquad(UUID actorUuid) {
        if (!isEnabled()) {
            return disabledResult();
        }
        Squad squad = getPlayerSquad(actorUuid).orElse(null);
        if (squad == null) {
            return notInSquadResult();
        }
        SquadMember actor = getMember(squad.squadId(), actorUuid).orElse(null);
        if (actor == null || !actor.role().canDisband()) {
            return ServiceResult.fail("squad.no-perm-disband", "&c只有隊長可以解散小隊。");
        }
        UUID squadId = squad.squadId();
        if (repository != null) {
            repository.disbandSquadTransaction(squadId);
        }
        Map<UUID, SquadMember> members = membersBySquad.remove(squadId);
        if (members != null) {
            for (UUID memberUuid : members.keySet()) {
                primarySquadByPlayer.remove(memberUuid, squadId);
                squadChatModePlayers.remove(memberUuid);
            }
        }
        invitesById.values().removeIf(inv -> inv.squadId().equals(squadId));
        List<SquadLink> links = linksBySquad.remove(squadId);
        if (links != null) {
            for (SquadLink link : links) {
                removeResourceIndexEntry(link);
            }
        }
        squadsById.remove(squadId);
        onInvalidate.run();
        return ServiceResult.ok("squad.disbanded",
                "&e已解散小隊「" + squad.colorCode() + squad.name() + "&e」，所有成員關聯與跨模組授權已即時撤銷。");
    }

    public synchronized ServiceResult toggleNotify(UUID playerUuid) {
        if (!isEnabled()) {
            return disabledResult();
        }
        Squad squad = getPlayerSquad(playerUuid).orElse(null);
        if (squad == null) {
            return notInSquadResult();
        }
        SquadMember member = getMember(squad.squadId(), playerUuid).orElse(null);
        if (member == null) {
            return notInSquadResult();
        }
        boolean next = !member.notifyEnabled();
        if (repository != null) {
            repository.updateMemberNotify(squad.squadId(), playerUuid, next);
        }
        membersBySquad.get(squad.squadId()).put(playerUuid,
                new SquadMember(squad.squadId(), playerUuid, member.role(), next, member.joinedAt()));
        return ServiceResult.ok("squad.notify-toggled",
                next ? "&a已開啟小隊動態通知。" : "&e已靜音小隊動態通知。");
    }

    public synchronized ServiceResult bindResource(
            UUID ownerUuid,
            SquadLinkModule module,
            String resourceId,
            String grantLevel
    ) {
        if (!isEnabled()) {
            return disabledResult();
        }
        if (!isModuleIntegrationEnabled(module)) {
            return ServiceResult.fail("squad.integration-disabled", "&e目前伺服器未開啟「" + module.displayName() + "」小隊整合。");
        }
        Squad squad = getPlayerSquad(ownerUuid).orElse(null);
        if (squad == null) {
            return notInSquadResult();
        }
        SquadLink link = new SquadLink(squad.squadId(), module, resourceId, grantLevel, ownerUuid, clockMs.getAsLong());
        if (repository != null) {
            repository.upsertLink(link);
        }
        removeSpecificLink(squad.squadId(), module, resourceId);
        indexLink(link);
        onInvalidate.run();
        return ServiceResult.ok("squad.linked", "&a已將此" + module.displayName() + "授權給小隊（" + grantLevel + "）。");
    }

    public synchronized ServiceResult unlinkResource(UUID ownerUuid, SquadLinkModule module, String resourceId) {
        if (!isEnabled()) {
            return disabledResult();
        }
        Squad squad = getPlayerSquad(ownerUuid).orElse(null);
        if (squad == null) {
            return notInSquadResult();
        }
        if (repository != null) {
            repository.deleteLink(squad.squadId(), module, resourceId);
        }
        removeSpecificLink(squad.squadId(), module, resourceId);
        onInvalidate.run();
        return ServiceResult.ok("squad.unlinked", "&e已解除此" + module.displayName() + "的小隊授權。");
    }

    public synchronized void unlinkResourceGlobally(SquadLinkModule module, String resourceId) {
        if (module == null || resourceId == null || resourceId.isBlank()) {
            return;
        }
        if (repository != null && dbReady) {
            repository.deleteLinksByResource(module, resourceId);
        }
        CopyOnWriteArrayList<SquadLink> list = linksByResource.get(module).remove(resourceId);
        if (list != null) {
            for (SquadLink link : list) {
                CopyOnWriteArrayList<SquadLink> sqList = linksBySquad.get(link.squadId());
                if (sqList != null) {
                    sqList.removeIf(l -> l.moduleType() == module && l.resourceId().equals(resourceId));
                }
            }
            onInvalidate.run();
        }
    }

    private void removeMemberInternal(UUID squadId, UUID playerUuid) {
        if (repository != null) {
            repository.removeMemberAndOwnLinks(squadId, playerUuid);
        }
        Map<UUID, SquadMember> members = membersBySquad.get(squadId);
        if (members != null) {
            members.remove(playerUuid);
        }
        primarySquadByPlayer.remove(playerUuid, squadId);
        squadChatModePlayers.remove(playerUuid);

        CopyOnWriteArrayList<SquadLink> sqLinks = linksBySquad.get(squadId);
        if (sqLinks != null) {
            List<SquadLink> removed = new ArrayList<>();
            for (SquadLink link : sqLinks) {
                if (link.linkedBy().equals(playerUuid)) {
                    removed.add(link);
                }
            }
            for (SquadLink r : removed) {
                sqLinks.remove(r);
                removeResourceIndexEntry(r);
            }
        }
        onInvalidate.run();
    }

    private void indexLink(SquadLink link) {
        linksBySquad.computeIfAbsent(link.squadId(), k -> new CopyOnWriteArrayList<>()).add(link);
        linksByResource.get(link.moduleType())
                .computeIfAbsent(link.resourceId(), k -> new CopyOnWriteArrayList<>())
                .add(link);
    }

    private void removeSpecificLink(UUID squadId, SquadLinkModule module, String resourceId) {
        CopyOnWriteArrayList<SquadLink> sqList = linksBySquad.get(squadId);
        if (sqList != null) {
            sqList.removeIf(l -> l.moduleType() == module && l.resourceId().equals(resourceId));
        }
        CopyOnWriteArrayList<SquadLink> resList = linksByResource.get(module).get(resourceId);
        if (resList != null) {
            resList.removeIf(l -> l.squadId().equals(squadId));
            if (resList.isEmpty()) {
                linksByResource.get(module).remove(resourceId, resList);
            }
        }
    }

    private void removeResourceIndexEntry(SquadLink link) {
        CopyOnWriteArrayList<SquadLink> resList = linksByResource.get(link.moduleType()).get(link.resourceId());
        if (resList != null) {
            resList.removeIf(l -> l.squadId().equals(link.squadId()));
            if (resList.isEmpty()) {
                linksByResource.get(link.moduleType()).remove(link.resourceId(), resList);
            }
        }
    }

    private void purgeExpiredInvites() {
        long now = clockMs.getAsLong();
        invitesById.values().removeIf(inv -> inv.isExpired(now));
    }

    private static ServiceResult disabledResult() {
        return ServiceResult.fail("squad.disabled", "&e統一小隊系統目前尚未啟用（或資料庫不可用）。");
    }

    private static ServiceResult notInSquadResult() {
        return ServiceResult.fail("squad.not-in-squad", "&e你目前尚未加入任何小隊，請先建立或接受邀請。");
    }
}
