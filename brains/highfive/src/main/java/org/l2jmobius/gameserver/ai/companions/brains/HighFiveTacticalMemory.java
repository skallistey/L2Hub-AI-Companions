package org.l2jmobius.gameserver.ai.companions.brains;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Small deterministic encounter memory. It stores only factual outcomes supplied
 * by the future server adapter and emits tactical recommendations, never actions.
 *
 * The bounded event window avoids unbounded growth and naturally lets old
 * observations lose influence as newer encounters are recorded.
 */
public final class HighFiveTacticalMemory
{
    public enum EncounterType { ORDINARY, ELITE, RAID_BOSS, PLAYER }
    public enum Outcome
    {
        ABILITY_RESISTED, ABILITY_INTERRUPTED, TARGET_ESCAPED,
        COMPANION_DIED, PARTY_WIPE, RESOURCE_EXHAUSTED,
        CONTROL_SUCCEEDED, ENCOUNTER_WON
    }
    public enum Advice
    {
        SUPPRESS_REPEATEDLY_RESISTED_ABILITY,
        CHANGE_SKILL_TIMING,
        PRIORITIZE_CONTROL_AND_STICKINESS,
        INCREASE_DEFENSIVE_CAUTION,
        REDUCE_AGGRESSION_AND_REASSESS,
        CONSERVE_MP_AND_OPTIONAL_SKILLS,
        REUSE_SUCCESSFUL_CONTROL_WHEN_VALID,
        CONTINUE_NORMAL_POLICY
    }

    public static final class Observation
    {
        public final EncounterType encounterType;
        public final Outcome outcome;
        public final HighFiveProfessionBrain.Ability ability;
        public final int opponentClassId;

        public Observation(EncounterType encounterType, Outcome outcome,
            HighFiveProfessionBrain.Ability ability, int opponentClassId)
        {
            this.encounterType=Objects.requireNonNull(encounterType,"encounterType");
            this.outcome=Objects.requireNonNull(outcome,"outcome");
            this.ability=ability;
            this.opponentClassId=Math.max(0,opponentClassId);
            if ((outcome==Outcome.ABILITY_RESISTED || outcome==Outcome.ABILITY_INTERRUPTED)
                && ability==null)
                throw new IllegalArgumentException("Ability outcome requires an ability");
        }
    }

    public static final class Recommendation
    {
        public final Advice advice;
        public final HighFiveProfessionBrain.Ability ability;
        public final String reason;

        private Recommendation(Advice advice, HighFiveProfessionBrain.Ability ability, String reason)
        {
            this.advice=advice; this.ability=ability; this.reason=reason;
        }
    }

    private static final int MAX_OBSERVATIONS=128;
    private static final int RESIST_THRESHOLD=2;
    private static final int INTERRUPT_THRESHOLD=2;
    private static final int ESCAPE_THRESHOLD=2;

    private final Deque<Observation> history=new ArrayDeque<>();

    public void record(Observation observation)
    {
        history.addLast(Objects.requireNonNull(observation,"observation"));
        while(history.size()>MAX_OBSERVATIONS) history.removeFirst();
    }

    public int size() { return history.size(); }

    public List<Observation> observations()
    {
        return List.copyOf(history);
    }

    /**
     * Returns encounter-specific advice. Only observations for the requested
     * encounter type and opponent class are considered; class ID 0 is a wildcard.
     */
    public List<Recommendation> advise(EncounterType encounterType, int opponentClassId)
    {
        Objects.requireNonNull(encounterType,"encounterType");
        List<Observation> relevant=new ArrayList<>();
        for(Observation o:history)
            if(o.encounterType==encounterType
                && (opponentClassId<=0 || o.opponentClassId==0 || o.opponentClassId==opponentClassId))
                relevant.add(o);

        Map<HighFiveProfessionBrain.Ability,Integer> resisted=new EnumMap<>(HighFiveProfessionBrain.Ability.class);
        Map<HighFiveProfessionBrain.Ability,Integer> interrupted=new EnumMap<>(HighFiveProfessionBrain.Ability.class);
        int escapes=0, deaths=0, wipes=0, resourceExhaustions=0, controlSuccesses=0;
        for(Observation o:relevant)
        {
            switch(o.outcome)
            {
                case ABILITY_RESISTED -> resisted.merge(o.ability,1,Integer::sum);
                case ABILITY_INTERRUPTED -> interrupted.merge(o.ability,1,Integer::sum);
                case TARGET_ESCAPED -> escapes++;
                case COMPANION_DIED -> deaths++;
                case PARTY_WIPE -> wipes++;
                case RESOURCE_EXHAUSTED -> resourceExhaustions++;
                case CONTROL_SUCCEEDED -> controlSuccesses++;
                case ENCOUNTER_WON -> { /* A win is useful history but does not alone justify a tactic change. */ }
            }
        }

        List<Recommendation> result=new ArrayList<>();
        resisted.forEach((ability,count) -> {
            if(count>=RESIST_THRESHOLD)
                result.add(new Recommendation(Advice.SUPPRESS_REPEATEDLY_RESISTED_ABILITY,ability,
                    ability+" was repeatedly resisted in this encounter profile; deprioritize it and let the adapter validate alternatives."));
        });
        interrupted.forEach((ability,count) -> {
            if(count>=INTERRUPT_THRESHOLD)
                result.add(new Recommendation(Advice.CHANGE_SKILL_TIMING,ability,
                    ability+" was repeatedly interrupted; change timing or create a safer opening."));
        });
        if(escapes>=ESCAPE_THRESHOLD)
            result.add(new Recommendation(Advice.PRIORITIZE_CONTROL_AND_STICKINESS,null,
                "Targets repeatedly escaped; prioritize available slow, root, stun or gap-closing options."));
        if(deaths>0)
            result.add(new Recommendation(Advice.INCREASE_DEFENSIVE_CAUTION,null,
                "A companion died in this encounter profile; favor safer positioning and defensive resources."));
        if(wipes>0)
            result.add(new Recommendation(Advice.REDUCE_AGGRESSION_AND_REASSESS,null,
                "The party previously wiped; reassess pull size, target focus and recovery before re-engaging."));
        if(resourceExhaustions>0)
            result.add(new Recommendation(Advice.CONSERVE_MP_AND_OPTIONAL_SKILLS,null,
                "Resources were exhausted; preserve MP and avoid optional skills until recovery."));
        if(controlSuccesses>=2)
            result.add(new Recommendation(Advice.REUSE_SUCCESSFUL_CONTROL_WHEN_VALID,null,
                "Control effects repeatedly succeeded; prefer the same control family when current conditions allow."));
        if(result.isEmpty())
            result.add(new Recommendation(Advice.CONTINUE_NORMAL_POLICY,null,
                "No repeated negative pattern is present; keep the profession and party policies unchanged."));
        return List.copyOf(result);
    }
}
