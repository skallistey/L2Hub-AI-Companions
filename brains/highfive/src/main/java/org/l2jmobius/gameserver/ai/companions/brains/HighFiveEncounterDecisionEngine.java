package org.l2jmobius.gameserver.ai.companions.brains;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Deterministic whole-encounter risk evaluator.
 *
 * All measurements are supplied by a future game-server adapter. This class
 * estimates tactical pressure from those facts and returns policy intents; it
 * does not inspect the world, move characters, or execute skills.
 */
public final class HighFiveEncounterDecisionEngine
{
    public enum Decision
    {
        HOLD_POSITION, WAIT_FOR_OWNER, WAIT_FOR_REINFORCEMENTS, HOLD_FOR_RECOVERY,
        RETREAT_TO_SAFE_POINT, DISENGAGE_AND_REGROUP, PROTECT_PARTY,
        ENGAGE_CAUTIOUSLY, ENGAGE, CONTINUE_PROFESSION_POLICY
    }

    public static final class Intent
    {
        public final Decision decision;
        public final int riskScore;
        public final String reason;

        private Intent(Decision decision, int riskScore, String reason)
        {
            this.decision = decision;
            this.riskScore = riskScore;
            this.reason = reason;
        }
    }

    public static final class Snapshot
    {
        public final HighFiveProfessionBrain.Mode mode;
        public final boolean ownerAvailable, inCombat, partyThreatened, safeEscapeRoute;
        public final boolean boss, elite, environmentalHazard, reinforcementsExpected;
        public final boolean memoryAdvisesCaution;
        public final int enemyCount, nearbyAdds, partyLiving, partyDead, healerCount, tankCount;
        public final int averageHp, minimumHp, averageMp, partyPower, enemyPower;

        private Snapshot(Builder b)
        {
            mode=b.mode; ownerAvailable=b.ownerAvailable; inCombat=b.inCombat;
            partyThreatened=b.partyThreatened; safeEscapeRoute=b.safeEscapeRoute;
            boss=b.boss; elite=b.elite; environmentalHazard=b.environmentalHazard;
            reinforcementsExpected=b.reinforcementsExpected; memoryAdvisesCaution=b.memoryAdvisesCaution;
            enemyCount=b.enemyCount; nearbyAdds=b.nearbyAdds; partyLiving=b.partyLiving;
            partyDead=b.partyDead; healerCount=b.healerCount; tankCount=b.tankCount;
            averageHp=b.averageHp; minimumHp=b.minimumHp; averageMp=b.averageMp;
            partyPower=b.partyPower; enemyPower=b.enemyPower;
        }

        public static Builder builder() { return new Builder(); }

        public static final class Builder
        {
            private HighFiveProfessionBrain.Mode mode=HighFiveProfessionBrain.Mode.ASSIST;
            private boolean ownerAvailable=true, inCombat, partyThreatened, safeEscapeRoute=true;
            private boolean boss, elite, environmentalHazard, reinforcementsExpected, memoryAdvisesCaution;
            private int enemyCount=1, nearbyAdds, partyLiving=1, partyDead, healerCount, tankCount;
            private int averageHp=100, minimumHp=100, averageMp=100, partyPower=100, enemyPower=100;

            public Builder mode(HighFiveProfessionBrain.Mode v){mode=Objects.requireNonNull(v);return this;}
            public Builder ownerAvailable(boolean v){ownerAvailable=v;return this;}
            public Builder inCombat(boolean v){inCombat=v;return this;}
            public Builder partyThreatened(boolean v){partyThreatened=v;return this;}
            public Builder safeEscapeRoute(boolean v){safeEscapeRoute=v;return this;}
            public Builder boss(boolean v){boss=v;return this;}
            public Builder elite(boolean v){elite=v;return this;}
            public Builder environmentalHazard(boolean v){environmentalHazard=v;return this;}
            public Builder reinforcementsExpected(boolean v){reinforcementsExpected=v;return this;}
            public Builder memoryAdvisesCaution(boolean v){memoryAdvisesCaution=v;return this;}
            public Builder enemyCount(int v){enemyCount=Math.max(0,v);return this;}
            public Builder nearbyAdds(int v){nearbyAdds=Math.max(0,v);return this;}
            public Builder partyLiving(int v){partyLiving=Math.max(0,v);return this;}
            public Builder partyDead(int v){partyDead=Math.max(0,v);return this;}
            public Builder healerCount(int v){healerCount=Math.max(0,v);return this;}
            public Builder tankCount(int v){tankCount=Math.max(0,v);return this;}
            public Builder averageHp(int v){averageHp=clamp(v);return this;}
            public Builder minimumHp(int v){minimumHp=clamp(v);return this;}
            public Builder averageMp(int v){averageMp=clamp(v);return this;}
            public Builder partyPower(int v){partyPower=Math.max(1,v);return this;}
            public Builder enemyPower(int v){enemyPower=Math.max(0,v);return this;}
            public Snapshot build(){return new Snapshot(this);}
            private static int clamp(int v){return Math.max(0,Math.min(100,v));}
        }
    }

    private HighFiveEncounterDecisionEngine() {}

    public static List<Intent> evaluate(Snapshot s)
    {
        Objects.requireNonNull(s,"snapshot");
        if(s.mode==HighFiveProfessionBrain.Mode.STAY)
            return List.of(intent(Decision.HOLD_POSITION,0,"STAY is an absolute owner command."));
        if(!s.ownerAvailable)
            return List.of(intent(Decision.WAIT_FOR_OWNER,0,"Owner is unavailable; do not roam or start an encounter."));
        if(s.enemyCount==0 && !s.inCombat)
            return List.of(intent(Decision.CONTINUE_PROFESSION_POLICY,0,"No active encounter; defer to formation and profession policy."));

        int risk=0;
        List<String> reasons=new ArrayList<>();
        if(s.minimumHp<=15){risk+=35;reasons.add("at least one living member is at critical HP");}
        else if(s.minimumHp<=30){risk+=18;reasons.add("lowest party HP is low");}
        if(s.averageHp<=35){risk+=20;reasons.add("party average HP is low");}
        if(s.partyDead>0){risk+=Math.min(30,s.partyDead*15);reasons.add("party members are dead");}
        if(s.partyLiving>0 && s.enemyCount+s.nearbyAdds>s.partyLiving*2){risk+=18;reasons.add("party is heavily outnumbered");}
        else if(s.partyLiving>0 && s.enemyCount+s.nearbyAdds>s.partyLiving){risk+=8;reasons.add("enemy numbers exceed living party members");}
        if((long)s.enemyPower>(long)s.partyPower*3/2){risk+=35;reasons.add("estimated enemy strength greatly exceeds party strength");}
        else if((long)s.enemyPower>(long)s.partyPower*11/10){risk+=20;reasons.add("estimated enemy strength exceeds party strength");}
        if(s.boss){risk+=10;reasons.add("boss encounter requires additional caution");}
        else if(s.elite){risk+=6;reasons.add("elite enemy increases encounter pressure");}
        if(s.environmentalHazard){risk+=25;reasons.add("environment contains a reported hazard");}
        if(s.partyThreatened && s.tankCount==0){risk+=12;reasons.add("party is under threat without a dedicated tank");}
        if(s.healerCount==0 && s.averageHp<65){risk+=10;reasons.add("injured party has no healer");}
        if(s.memoryAdvisesCaution){risk+=15;reasons.add("tactical memory recommends caution for this encounter");}
        risk=Math.min(100,risk);
        String explanation=reasons.isEmpty()?"Party readiness and estimated encounter pressure are acceptable.":
            String.join("; ",reasons)+".";

        if((s.minimumHp<=8 || risk>=65) && s.safeEscapeRoute)
            return List.of(intent(Decision.RETREAT_TO_SAFE_POINT,risk,"High defeat risk; safe escape is available. "+explanation));
        if(s.minimumHp<=8 || risk>=65)
            return List.of(intent(Decision.PROTECT_PARTY,risk,"Defeat risk is critical and no safe escape route is reported; defend and create a recovery window. "+explanation));
        if(s.averageMp<=8 && risk<35)
            return List.of(intent(Decision.HOLD_FOR_RECOVERY,risk,"Resources are exhausted while immediate pressure is low; recover before continuing."));
        if(risk>=40 && s.reinforcementsExpected)
            return List.of(intent(Decision.WAIT_FOR_REINFORCEMENTS,risk,"Encounter pressure is high and reinforcements are expected. "+explanation));
        if(risk>=35 && !s.safeEscapeRoute)
            return List.of(intent(Decision.PROTECT_PARTY,risk,"Encounter is unfavorable but no safe disengagement route is reported; hold defensively. "+explanation));
        if(risk>=35)
            return List.of(intent(Decision.DISENGAGE_AND_REGROUP,risk,"Current encounter is unfavorable; break contact and regroup. "+explanation));
        if(risk>=15 || s.boss || s.elite)
            return List.of(intent(Decision.ENGAGE_CAUTIOUSLY,risk,"Proceed with defensive priorities and controlled target selection. "+explanation));
        return List.of(intent(Decision.ENGAGE,risk,explanation));
    }

    private static Intent intent(Decision decision,int risk,String reason)
    {
        return new Intent(decision,risk,reason);
    }
}
