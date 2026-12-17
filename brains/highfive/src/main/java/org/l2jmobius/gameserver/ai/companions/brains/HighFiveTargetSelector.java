package org.l2jmobius.gameserver.ai.companions.brains;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Deterministic target ranking kept separate from action selection.
 * Candidate facts must be supplied by a future server adapter; this class
 * never queries the world or changes the companion's assigned focus.
 */
public final class HighFiveTargetSelector
{
    public static final class Candidate
    {
        public final int objectId;
        public final boolean eligible, attackingHealer, attackingOwner, attackingParty;
        public final boolean casting, boss, ownerMarked, lowHealth;
        public final int distance;

        public Candidate(int objectId, boolean eligible, boolean attackingHealer,
            boolean attackingOwner, boolean attackingParty, boolean casting,
            boolean boss, boolean ownerMarked, boolean lowHealth, int distance)
        {
            this.objectId = objectId;
            this.eligible = eligible;
            this.attackingHealer = attackingHealer;
            this.attackingOwner = attackingOwner;
            this.attackingParty = attackingParty;
            this.casting = casting;
            this.boss = boss;
            this.ownerMarked = ownerMarked;
            this.lowHealth = lowHealth;
            this.distance = Math.max(0, distance);
        }
    }

    private static final class Ranked
    {
        private final Candidate candidate;
        private final int score;
        private final int order;
        private Ranked(Candidate candidate, int score, int order)
        {
            this.candidate = candidate;
            this.score = score;
            this.order = order;
        }
    }

    private HighFiveTargetSelector() {}

    /**
     * Returns candidates in descending tactical priority. Ineligible targets
     * and unknown professions are ignored. Equal scores retain input order.
     */
    public static List<Candidate> rank(int classId, List<Candidate> candidates)
    {
        Objects.requireNonNull(candidates, "candidates");
        HighFiveProfessionBrain.Profile profile = HighFiveProfessionBrain.profile(classId);
        if (profile == null || profile.role == HighFiveProfessionBrain.Role.HEALER
            || profile.role == HighFiveProfessionBrain.Role.BUFFER)
        {
            return List.of();
        }

        List<Ranked> ranked = new ArrayList<>();
        int order = 0;
        for (Candidate candidate : candidates)
        {
            if (candidate != null && candidate.eligible)
            {
                int score = score(profile.role, candidate);
                ranked.add(new Ranked(candidate, score, order));
            }
            order++;
        }
        ranked.sort(Comparator.comparingInt((Ranked r) -> r.score).reversed()
            .thenComparingInt(r -> r.order));
        List<Candidate> result = new ArrayList<>(ranked.size());
        for (Ranked item : ranked)
        {
            result.add(item.candidate);
        }
        return List.copyOf(result);
    }

    private static int score(HighFiveProfessionBrain.Role role, Candidate c)
    {
        int score = 0;
        if (c.ownerMarked) score += 100;
        if (c.attackingHealer) score += role == HighFiveProfessionBrain.Role.TANK
            || role == HighFiveProfessionBrain.Role.FRONTLINE ? 180 : 70;
        if (c.attackingOwner) score += role == HighFiveProfessionBrain.Role.TANK
            || role == HighFiveProfessionBrain.Role.FRONTLINE ? 140 : 90;
        if (c.attackingParty) score += role == HighFiveProfessionBrain.Role.TANK
            || role == HighFiveProfessionBrain.Role.FRONTLINE ? 110 : 45;
        if (c.casting) score += 35;
        if (c.lowHealth) score += 20;
        if (c.boss) score += 15;
        // Prefer a reachable target only as a tie-breaker; never let distance
        // outweigh a real threat or the owner's explicit mark.
        score += Math.max(0, 10 - (c.distance / 200));
        return score;
    }
}
