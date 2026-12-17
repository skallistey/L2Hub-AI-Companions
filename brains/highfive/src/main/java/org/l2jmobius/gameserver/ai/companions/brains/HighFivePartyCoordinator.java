package org.l2jmobius.gameserver.ai.companions.brains;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Deterministic party coordination policy for High Five companions.
 *
 * The coordinator consumes a snapshot supplied by a future L2Hub adapter and
 * emits assignments only. It does not move characters, cast skills, or mutate
 * game state. All object IDs and tactical facts must come from the adapter.
 */
public final class HighFivePartyCoordinator
{
    public enum Action
    {
        HOLD_FOR_REVIVE, PROTECT_PARTY, TANK_ASSIGNED_THREAT, FRONTLINE_INTERCEPT,
        HEAL_CRITICAL_ALLY, HEAL_PARTY, SUPPORT_PARTY, ATTACK_ASSIGNED_TARGET,
        AVOID_AOE, USE_AOE_IF_SAFE, WAIT, CONTINUE_PROFESSION_BRAIN
    }

    public static final class Enemy
    {
        public final int objectId;
        public final boolean eligible, ownerMarked, attackingHealer, attackingOwner, attackingParty, boss;
        public final int hpPercent;
        public final boolean alliesInsideAoe;

        public Enemy(int objectId, boolean eligible, boolean ownerMarked, boolean attackingHealer,
            boolean attackingOwner, boolean attackingParty, boolean boss, int hpPercent, boolean alliesInsideAoe)
        {
            if (objectId <= 0) throw new IllegalArgumentException("enemy objectId must be positive");
            this.objectId=objectId; this.eligible=eligible; this.ownerMarked=ownerMarked;
            this.attackingHealer=attackingHealer; this.attackingOwner=attackingOwner;
            this.attackingParty=attackingParty; this.boss=boss;
            this.hpPercent=clamp(hpPercent); this.alliesInsideAoe=alliesInsideAoe;
        }
    }

    public static final class Member
    {
        public final int objectId, classId, hpPercent, mpPercent, currentTargetId;
        public final boolean alive, criticalNeed, groupHealNeed, cleanseNeed, aoeRequested;

        public Member(int objectId, int classId, boolean alive, int hpPercent, int mpPercent,
            int currentTargetId, boolean criticalNeed, boolean groupHealNeed, boolean cleanseNeed, boolean aoeRequested)
        {
            if (objectId <= 0) throw new IllegalArgumentException("member objectId must be positive");
            this.objectId=objectId; this.classId=classId; this.alive=alive;
            this.hpPercent=clamp(hpPercent); this.mpPercent=clamp(mpPercent);
            this.currentTargetId=currentTargetId; this.criticalNeed=criticalNeed;
            this.groupHealNeed=groupHealNeed; this.cleanseNeed=cleanseNeed; this.aoeRequested=aoeRequested;
        }
    }

    public static final class Snapshot
    {
        public final int ownerObjectId;
        public final boolean ownerAlive, reviveSafe, partyInCombat;
        public final List<Member> members;
        public final List<Enemy> enemies;

        public Snapshot(int ownerObjectId, boolean ownerAlive, boolean reviveSafe, boolean partyInCombat,
            List<Member> members, List<Enemy> enemies)
        {
            this.ownerObjectId=ownerObjectId; this.ownerAlive=ownerAlive;
            this.reviveSafe=reviveSafe; this.partyInCombat=partyInCombat;
            this.members=List.copyOf(Objects.requireNonNull(members));
            this.enemies=List.copyOf(Objects.requireNonNull(enemies));
        }
    }

    public static final class Assignment
    {
        public final int memberObjectId, targetObjectId, supportTargetObjectId;
        public final Action action;
        public final boolean aoeAllowed;
        public final String reason;

        private Assignment(int memberId, Action action, int targetId, int supportTargetId,
            boolean aoeAllowed, String reason)
        {
            this.memberObjectId=memberId; this.action=action; this.targetObjectId=targetId;
            this.supportTargetObjectId=supportTargetId; this.aoeAllowed=aoeAllowed; this.reason=reason;
        }
    }

    private HighFivePartyCoordinator() {}

    public static List<Assignment> coordinate(Snapshot snapshot)
    {
        Objects.requireNonNull(snapshot, "snapshot");
        List<Member> members=new ArrayList<>(snapshot.members);
        members.sort(Comparator.comparingInt(m -> m.objectId));
        List<Enemy> enemies=new ArrayList<>();
        for (Enemy e : snapshot.enemies) if (e.eligible) enemies.add(e);
        enemies.sort(Comparator.comparingInt(e -> e.objectId));

        List<Member> living=new ArrayList<>();
        List<Member> dead=new ArrayList<>();
        for (Member m : members) (m.alive ? living : dead).add(m);

        Member primaryTank=chooseTank(living);
        Member frontline=primaryTank==null ? chooseRole(living, HighFiveProfessionBrain.Role.FRONTLINE) : null;
        Member primaryHealer=chooseRole(living, HighFiveProfessionBrain.Role.HEALER);
        Map<Integer,Integer> targetLoad=new HashMap<>();
        Set<String> supportReservations=new HashSet<>();
        List<Assignment> result=new ArrayList<>();

        // A dead companion is never assigned combat work. When safe, the group
        // prioritizes holding the area so a future adapter can initiate revival.
        for (Member m : members)
        {
            if (!m.alive)
            {
                result.add(new Assignment(m.objectId, snapshot.reviveSafe ? Action.HOLD_FOR_REVIVE : Action.WAIT,
                    0, 0, false, snapshot.reviveSafe
                        ? "Dead member: hold the area and prioritize a safe revive."
                        : "Dead member: wait; the snapshot does not permit a safe revive."));
            }
        }

        boolean anyDead=!dead.isEmpty();
        for (Member m : living)
        {
            HighFiveProfessionBrain.Profile profile=HighFiveProfessionBrain.profile(m.classId);
            if (profile==null)
            {
                result.add(new Assignment(m.objectId, Action.CONTINUE_PROFESSION_BRAIN, 0, 0, false,
                    "Unknown class: preserve native profession behavior."));
                continue;
            }
            if (anyDead && snapshot.reviveSafe && (profile.role==HighFiveProfessionBrain.Role.TANK
                || profile.role==HighFiveProfessionBrain.Role.FRONTLINE))
            {
                result.add(new Assignment(m.objectId, Action.PROTECT_PARTY, 0, 0, false,
                    "Protect the party while a fallen companion is eligible for revival."));
                continue;
            }

            if (profile.role==HighFiveProfessionBrain.Role.HEALER || profile.role==HighFiveProfessionBrain.Role.BUFFER)
            {
                Member critical=chooseSupportTarget(living, m, true, supportReservations);
                if (critical!=null)
                {
                    reserve(supportReservations, "critical", critical.objectId);
                    result.add(new Assignment(m.objectId, Action.HEAL_CRITICAL_ALLY, 0, critical.objectId, false,
                        "Only one support companion reserves the emergency action for this ally."));
                    continue;
                }
                Member groupNeed=chooseSupportTarget(living, m, false, supportReservations);
                if (groupNeed!=null && (profile.role==HighFiveProfessionBrain.Role.HEALER || m.cleanseNeed))
                {
                    reserve(supportReservations, "group", groupNeed.objectId);
                    result.add(new Assignment(m.objectId, profile.role==HighFiveProfessionBrain.Role.HEALER
                        ? Action.HEAL_PARTY : Action.SUPPORT_PARTY, 0, groupNeed.objectId, false,
                        "Support work is assigned once; duplicate support reservations are avoided."));
                    continue;
                }
                if (profile.role==HighFiveProfessionBrain.Role.HEALER && primaryHealer!=null
                    && primaryHealer.objectId!=m.objectId)
                {
                    result.add(new Assignment(m.objectId, Action.SUPPORT_PARTY, 0, 0, false,
                        "Secondary healer remains available for unreserved support needs."));
                    continue;
                }
            }

            if (profile.role==HighFiveProfessionBrain.Role.TANK && primaryTank!=null && primaryTank.objectId==m.objectId)
            {
                Enemy threat=bestThreat(enemies);
                if (threat!=null)
                {
                    result.add(new Assignment(m.objectId, Action.TANK_ASSIGNED_THREAT, threat.objectId, 0, false,
                        "Primary dedicated tank owns party-threat interception."));
                    targetLoad.merge(threat.objectId,1,Integer::sum);
                    continue;
                }
            }
            if (profile.role==HighFiveProfessionBrain.Role.FRONTLINE && frontline!=null && frontline.objectId==m.objectId)
            {
                Enemy threat=bestThreat(enemies);
                if (threat!=null)
                {
                    result.add(new Assignment(m.objectId, Action.FRONTLINE_INTERCEPT, threat.objectId, 0, false,
                        "Dreadnought/frontline intercepts only when no dedicated tank is available."));
                    targetLoad.merge(threat.objectId,1,Integer::sum);
                    continue;
                }
            }

            if (profile.role==HighFiveProfessionBrain.Role.TANK || profile.role==HighFiveProfessionBrain.Role.FRONTLINE)
            {
                result.add(new Assignment(m.objectId, Action.CONTINUE_PROFESSION_BRAIN, 0, 0, false,
                    "Another member owns primary threat interception; retain role-specific fallback behavior."));
                continue;
            }

            if (profile.role==HighFiveProfessionBrain.Role.HEALER || profile.role==HighFiveProfessionBrain.Role.BUFFER
                || profile.role==HighFiveProfessionBrain.Role.SUMMONER)
            {
                result.add(new Assignment(m.objectId, Action.CONTINUE_PROFESSION_BRAIN, 0, 0, false,
                    "No unreserved support task; retain the profession-specific policy."));
                continue;
            }

            Enemy target=chooseDamageTarget(enemies, targetLoad, m.currentTargetId);
            if (target==null)
            {
                result.add(new Assignment(m.objectId, Action.CONTINUE_PROFESSION_BRAIN, 0, 0, false,
                    "No eligible party target; do not acquire an unrelated enemy."));
                continue;
            }
            targetLoad.merge(target.objectId,1,Integer::sum);
            boolean aoeAllowed=m.aoeRequested && !target.alliesInsideAoe;
            result.add(new Assignment(m.objectId, aoeAllowed ? Action.USE_AOE_IF_SAFE : Action.ATTACK_ASSIGNED_TARGET,
                target.objectId, 0, aoeAllowed, aoeAllowed
                    ? "AoE requested and adapter reports no allies in the hit area."
                    : (m.aoeRequested ? "AoE suppressed because allies are inside the hit area." : "Single-target focus assigned by party coordination.")));
        }

        result.sort(Comparator.comparingInt(a -> a.memberObjectId));
        return List.copyOf(result);
    }

    private static Member chooseTank(List<Member> members)
    {
        return chooseRole(members, HighFiveProfessionBrain.Role.TANK);
    }

    private static Member chooseRole(List<Member> members, HighFiveProfessionBrain.Role role)
    {
        return members.stream().filter(m -> HighFiveProfessionBrain.profile(m.classId)!=null)
            .filter(m -> HighFiveProfessionBrain.profile(m.classId).role==role)
            .min(Comparator.comparingInt(m -> m.objectId)).orElse(null);
    }

    private static Enemy bestThreat(List<Enemy> enemies)
    {
        return enemies.stream().filter(e -> e.attackingHealer || e.attackingOwner || e.attackingParty)
            .min(Comparator.<Enemy>comparingInt(e -> e.attackingHealer ? 0 : e.attackingOwner ? 1 : 2)
                .thenComparingInt(e -> e.objectId)).orElse(null);
    }

    private static Member chooseSupportTarget(List<Member> members, Member provider, boolean criticalOnly,
        Set<String> reservations)
    {
        return members.stream().filter(m -> m.objectId!=provider.objectId)
            .filter(m -> criticalOnly ? m.criticalNeed : (m.groupHealNeed || m.cleanseNeed))
            .filter(m -> !reservations.contains((criticalOnly ? "critical:" : "group:")+m.objectId))
            .min(Comparator.<Member>comparingInt(m -> m.hpPercent).thenComparingInt(m -> m.objectId)).orElse(null);
    }

    private static void reserve(Set<String> reservations, String type, int objectId)
    {
        reservations.add(type+":"+objectId);
    }

    private static Enemy chooseDamageTarget(List<Enemy> enemies, Map<Integer,Integer> load, int currentTargetId)
    {
        return enemies.stream().min(Comparator.<Enemy>comparingInt(e -> score(e, load, currentTargetId))
            .thenComparingInt(e -> e.objectId)).orElse(null);
    }

    private static int score(Enemy e, Map<Integer,Integer> load, int currentTargetId)
    {
        int score=0;
        if (e.attackingHealer) score-=1000;
        else if (e.attackingOwner || e.attackingParty) score-=500;
        if (e.ownerMarked) score-=300;
        if (e.boss) score-=100;
        if (e.hpPercent<=15) score+=250; // avoid piling onto an almost-defeated target
        score+=load.getOrDefault(e.objectId,0)*120;
        if (e.objectId==currentTargetId) score-=20;
        return score;
    }

    private static int clamp(int value) { return Math.max(0,Math.min(100,value)); }
}
