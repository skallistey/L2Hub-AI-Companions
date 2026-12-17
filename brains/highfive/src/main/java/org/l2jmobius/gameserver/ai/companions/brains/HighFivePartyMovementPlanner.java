package org.l2jmobius.gameserver.ai.companions.brains;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Out-of-combat party formation policy. Geometry and path safety are supplied
 * by the adapter; this class only assigns validated candidate slots.
 */
public final class HighFivePartyMovementPlanner
{
    public enum Formation
    {
        FOLLOW_COLUMN, DEFENSIVE_WEDGE, SUPPORT_RING, COMPACT_GROUP, HOLD_FOR_REAR_GUARD,
        WAIT_FOR_MISSING_MEMBER, REGROUP_AT_OWNER, STAY_IN_PLACE, DEFER_TO_COMBAT
    }

    public enum Action
    {
        MOVE_TO_SLOT, HOLD_SLOT, RETURN_TO_OWNER, WAIT_FOR_PARTY, HOLD_FOR_REAR_GUARD,
        HOLD_POSITION, DEFER_TO_COMBAT, WAIT_FOR_OWNER
    }

    public static final class Member
    {
        public final int objectId;
        public final int classId;
        public final boolean alive;
        public final boolean available;
        public final int distanceToOwner;
        public final int distanceBehindParty;
        public final boolean safeToMove;
        public Member(int objectId, int classId, boolean alive, boolean available,
            int distanceToOwner, int distanceBehindParty, boolean safeToMove)
        {
            if (objectId <= 0) throw new IllegalArgumentException("objectId must be positive");
            this.objectId = objectId;
            this.classId = classId;
            this.alive = alive;
            this.available = available;
            this.distanceToOwner = Math.max(0, distanceToOwner);
            this.distanceBehindParty = Math.max(0, distanceBehindParty);
            this.safeToMove = safeToMove;
        }
    }

    /** A candidate already checked for geodata/path reachability by the adapter. */
    public static final class Slot
    {
        public final int slotId;
        public final HighFiveProfessionBrain.Role preferredRole;
        public final int distanceFromOwner;
        public final int distanceFromParty;
        public final boolean traversable;
        public final boolean safe;
        public Slot(int slotId, HighFiveProfessionBrain.Role preferredRole, int distanceFromOwner,
            int distanceFromParty, boolean traversable, boolean safe)
        {
            this.slotId = slotId;
            this.preferredRole = Objects.requireNonNull(preferredRole, "preferredRole");
            this.distanceFromOwner = Math.max(0, distanceFromOwner);
            this.distanceFromParty = Math.max(0, distanceFromParty);
            this.traversable = traversable;
            this.safe = safe;
        }
    }

    public static final class Snapshot
    {
        public final HighFiveProfessionBrain.Mode mode;
        public final boolean ownerAvailable;
        public final boolean inCombat;
        public final boolean ownerMoving;
        public final boolean ownerMovingFast;
        public final boolean partyThreatened;
        public final boolean rearGuardCanWaitSafely;
        public final int leashDistance;
        public final int regroupDistance;
        public final List<Member> members;
        public final List<Slot> slots;

        public Snapshot(HighFiveProfessionBrain.Mode mode, boolean ownerAvailable, boolean inCombat,
            boolean ownerMoving, boolean ownerMovingFast, boolean partyThreatened,
            boolean rearGuardCanWaitSafely, int leashDistance, int regroupDistance,
            List<Member> members, List<Slot> slots)
        {
            this.mode = Objects.requireNonNull(mode, "mode");
            this.ownerAvailable = ownerAvailable;
            this.inCombat = inCombat;
            this.ownerMoving = ownerMoving;
            this.ownerMovingFast = ownerMovingFast;
            this.partyThreatened = partyThreatened;
            this.rearGuardCanWaitSafely = rearGuardCanWaitSafely;
            this.leashDistance = Math.max(1, leashDistance);
            this.regroupDistance = Math.max(1, regroupDistance);
            this.members = List.copyOf(Objects.requireNonNull(members, "members"));
            this.slots = List.copyOf(Objects.requireNonNull(slots, "slots"));
        }
    }

    public static final class Assignment
    {
        public final int objectId;
        public final int slotId;
        public final Action action;
        public final String reason;
        private Assignment(int objectId, int slotId, Action action, String reason)
        {
            this.objectId = objectId;
            this.slotId = slotId;
            this.action = action;
            this.reason = reason;
        }
    }

    public static final class Plan
    {
        public final Formation formation;
        public final String reason;
        public final List<Assignment> assignments;
        private Plan(Formation formation, String reason, List<Assignment> assignments)
        {
            this.formation = formation;
            this.reason = reason;
            this.assignments = List.copyOf(assignments);
        }
    }

    private HighFivePartyMovementPlanner() {}

    public static Plan evaluate(Snapshot s)
    {
        Objects.requireNonNull(s, "snapshot");
        if (s.mode == HighFiveProfessionBrain.Mode.STAY)
            return uniform(s, Formation.STAY_IN_PLACE, Action.HOLD_POSITION, "STAY is authoritative.");
        if (!s.ownerAvailable)
            return uniform(s, Formation.REGROUP_AT_OWNER, Action.WAIT_FOR_OWNER, "Owner is unavailable; do not roam.");
        if (s.inCombat || s.partyThreatened)
            return uniform(s, Formation.DEFER_TO_COMBAT, Action.DEFER_TO_COMBAT,
                "Combat and party defence belong to the combat planners.");
        if (s.members.isEmpty())
            return new Plan(Formation.COMPACT_GROUP, "No companions require formation slots.", List.of());

        final List<Member> living = s.members.stream().filter(m -> m.alive && m.available)
            .sorted(Comparator.comparingInt((Member m) -> rolePriority(m.classId))
                .thenComparingInt(m -> m.objectId)).toList();
        final boolean missing = s.members.stream().anyMatch(m -> !m.alive || !m.available);
        final boolean trailing = living.stream().anyMatch(m -> m.distanceBehindParty > s.regroupDistance);
        if (trailing && s.rearGuardCanWaitSafely)
            return uniform(s, Formation.HOLD_FOR_REAR_GUARD, Action.HOLD_FOR_REAR_GUARD,
                "A living member is lagging; pause the group when safe.");
        if (trailing && !s.rearGuardCanWaitSafely)
            return uniform(s, Formation.WAIT_FOR_MISSING_MEMBER, Action.WAIT_FOR_PARTY,
                "A member is separated and waiting here is unsafe; request regroup.");

        final Formation formation = s.ownerMovingFast ? Formation.COMPACT_GROUP
            : (s.mode == HighFiveProfessionBrain.Mode.LEAD ? Formation.DEFENSIVE_WEDGE
                : (s.ownerMoving ? Formation.FOLLOW_COLUMN : Formation.SUPPORT_RING));
        final List<Slot> availableSlots = s.slots.stream().filter(slot -> slot.traversable && slot.safe)
            .sorted(Comparator.comparingInt(slot -> slot.slotId)).toList();
        final Set<Integer> usedSlots = new HashSet<>();
        final List<Assignment> out = new ArrayList<>();
        for (Member member : living)
        {
            if (member.distanceToOwner > s.leashDistance && member.safeToMove)
            {
                out.add(new Assignment(member.objectId, -1, Action.RETURN_TO_OWNER,
                    "Member is outside the leash; return before taking a formation slot."));
                continue;
            }
            Slot best = null;
            int bestScore = Integer.MAX_VALUE;
            final HighFiveProfessionBrain.Profile profile = HighFiveProfessionBrain.profile(member.classId);
            for (Slot slot : availableSlots)
            {
                if (usedSlots.contains(slot.slotId)) continue;
                int score = slot.distanceFromOwner + slot.distanceFromParty;
                if (profile != null && profile.role != slot.preferredRole) score += 1000;
                if (formation == Formation.COMPACT_GROUP) score += slot.distanceFromOwner * 2;
                if (formation == Formation.DEFENSIVE_WEDGE && profile != null
                    && (profile.role == HighFiveProfessionBrain.Role.TANK
                        || profile.role == HighFiveProfessionBrain.Role.FRONTLINE))
                    score -= 250;
                if (score < bestScore || (score == bestScore && best != null && slot.slotId < best.slotId))
                {
                    best = slot;
                    bestScore = score;
                }
            }
            if (best == null)
            {
                out.add(new Assignment(member.objectId, -1, Action.WAIT_FOR_PARTY,
                    "No unique safe, traversable formation slot was supplied."));
            }
            else
            {
                usedSlots.add(best.slotId);
                out.add(new Assignment(member.objectId, best.slotId, Action.MOVE_TO_SLOT,
                    "Assigned a unique safe slot matching the profession role."));
            }
        }
        if (missing)
            return new Plan(Formation.WAIT_FOR_MISSING_MEMBER,
                "Unavailable party member reported; living members keep safe slots and wait for recovery.", out);
        if (living.stream().anyMatch(m -> m.distanceToOwner > s.regroupDistance))
            return new Plan(Formation.REGROUP_AT_OWNER, "Party members are outside regroup distance.", out);
        return new Plan(formation, "Deterministic role-aware formation assigned.", out);
    }

    private static int rolePriority(int classId)
    {
        HighFiveProfessionBrain.Profile p = HighFiveProfessionBrain.profile(classId);
        if (p == null) return 5;
        return switch (p.role)
        {
            case TANK -> 0;
            case FRONTLINE -> 1;
            case HEALER, BUFFER -> 2;
            case DAMAGE, SUMMONER -> 3;
            case SPOILER -> 4;
        };
    }

    private static Plan uniform(Snapshot s, Formation formation, Action action, String reason)
    {
        List<Assignment> out = new ArrayList<>();
        s.members.stream().sorted(Comparator.comparingInt(m -> m.objectId))
            .forEach(m -> out.add(new Assignment(m.objectId, -1, action, reason)));
        return new Plan(formation, reason, out);
    }
}
