package org.l2jmobius.gameserver.ai.companions.brains;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Group survival and formation policy, evaluated before the profession rotation.
 * It consumes a snapshot supplied by a future server adapter and emits intents
 * only; it never moves a character or cancels native L2Hub behavior itself.
 */
public final class HighFiveCombatSituationPlanner
{
    public enum Action
    {
        HOLD_POSITION, WAIT_FOR_OWNER, RETURN_TO_OWNER, DISENGAGE_AND_REGROUP,
        RETREAT_TO_SAFE_RANGE, WAIT_FOR_RECOVERY, HOLD_FOR_PARTY, CONTINUE_ROLE_BRAIN
    }

    public static final class Situation
    {
        public final HighFiveProfessionBrain.Mode mode;
        public final int hp, mp, ownerDistance, leashDistance, formationDistance;
        public final boolean ownerAlive, inCombat, selfThreatened, partyThreatened;
        public final boolean healerThreatened, tankAvailable, tankIntercepted;
        public final boolean immediateDanger, safeToDisengage, partyMembersNearby;

        private Situation(Builder b)
        {
            mode=b.mode; hp=b.hp; mp=b.mp; ownerDistance=b.ownerDistance;
            leashDistance=b.leashDistance; formationDistance=b.formationDistance;
            ownerAlive=b.ownerAlive; inCombat=b.inCombat; selfThreatened=b.selfThreatened;
            partyThreatened=b.partyThreatened; healerThreatened=b.healerThreatened;
            tankAvailable=b.tankAvailable; tankIntercepted=b.tankIntercepted;
            immediateDanger=b.immediateDanger; safeToDisengage=b.safeToDisengage;
            partyMembersNearby=b.partyMembersNearby;
        }

        public static Builder builder() { return new Builder(); }
        public static final class Builder
        {
            private HighFiveProfessionBrain.Mode mode=HighFiveProfessionBrain.Mode.ASSIST;
            private int hp=100, mp=100, ownerDistance, leashDistance=2500, formationDistance=900;
            private boolean ownerAlive=true, inCombat, selfThreatened, partyThreatened;
            private boolean healerThreatened, tankAvailable, tankIntercepted;
            private boolean immediateDanger, safeToDisengage=true, partyMembersNearby=true;

            public Builder mode(HighFiveProfessionBrain.Mode v){mode=Objects.requireNonNull(v);return this;}
            public Builder hp(int v){hp=clamp(v);return this;}
            public Builder mp(int v){mp=clamp(v);return this;}
            public Builder ownerDistance(int v){ownerDistance=Math.max(0,v);return this;}
            public Builder leashDistance(int v){leashDistance=Math.max(1,v);return this;}
            public Builder formationDistance(int v){formationDistance=Math.max(1,v);return this;}
            public Builder ownerAlive(boolean v){ownerAlive=v;return this;}
            public Builder inCombat(boolean v){inCombat=v;return this;}
            public Builder threats(boolean self,boolean party,boolean healer){selfThreatened=self;partyThreatened=party;healerThreatened=healer;return this;}
            public Builder tank(boolean available,boolean intercepted){tankAvailable=available;tankIntercepted=intercepted;return this;}
            public Builder immediateDanger(boolean v){immediateDanger=v;return this;}
            public Builder safeToDisengage(boolean v){safeToDisengage=v;return this;}
            public Builder partyMembersNearby(boolean v){partyMembersNearby=v;return this;}
            public Situation build(){return new Situation(this);}
            private static int clamp(int v){return Math.max(0,Math.min(100,v));}
        }
    }

    public static final class Intent
    {
        public final Action action;
        public final String reason;
        private Intent(Action action,String reason){this.action=action;this.reason=reason;}
        @Override public String toString(){return action+": "+reason;}
    }

    private HighFiveCombatSituationPlanner() {}

    public static List<Intent> evaluate(int classId,Situation s)
    {
        Objects.requireNonNull(s,"situation");
        HighFiveProfessionBrain.Profile profile=HighFiveProfessionBrain.profile(classId);
        if(profile==null)return List.of(new Intent(Action.HOLD_POSITION,"Unknown profession: leave movement to native L2Hub AI."));
        if(s.mode==HighFiveProfessionBrain.Mode.STAY)
            return List.of(new Intent(Action.HOLD_POSITION,"STAY is an absolute movement override."));
        if(!s.ownerAlive)
            return List.of(new Intent(Action.WAIT_FOR_OWNER,"Do not roam or acquire unrelated targets while the owner is unavailable."));

        List<Intent> result=new ArrayList<>();
        boolean protectiveRole=profile.role==HighFiveProfessionBrain.Role.TANK
            || profile.role==HighFiveProfessionBrain.Role.FRONTLINE;
        boolean activePartyThreat=s.partyThreatened || s.healerThreatened;

        if(s.ownerDistance>s.leashDistance)
        {
            if(protectiveRole && activePartyThreat)
                result.add(new Intent(Action.HOLD_FOR_PARTY,"A tank/frontliner must not abandon an actively threatened group to chase its owner."));
            else if(!s.inCombat || s.safeToDisengage)
                result.add(new Intent(Action.DISENGAGE_AND_REGROUP,"Outside the configured leash: stop extending the fight and return to the owner."));
            else
                result.add(new Intent(Action.CONTINUE_ROLE_BRAIN,"Do not force a dangerous disengage while enemies are actively engaged."));
            return List.copyOf(result);
        }

        if(s.hp<=15 && s.selfThreatened && !(protectiveRole && activePartyThreat && s.immediateDanger))
            return List.of(new Intent(Action.RETREAT_TO_SAFE_RANGE,"Critical personal health: create distance before resuming the class rotation."));

        if(s.mp<=8 && !s.immediateDanger && !protectiveRole)
            return List.of(new Intent(Action.WAIT_FOR_RECOVERY,"MP reserve is exhausted; stop optional skill use and remain with the party."));

        if(s.partyThreatened && profile.role==HighFiveProfessionBrain.Role.HEALER
            && s.tankAvailable && !s.tankIntercepted)
            result.add(new Intent(Action.HOLD_FOR_PARTY,"Stay in support range while the available tank is given the chance to intercept."));

        if(s.ownerDistance>s.formationDistance && !s.partyMembersNearby && !s.inCombat)
            result.add(new Intent(Action.RETURN_TO_OWNER,"Outside combat and separated from the group: restore formation."));

        if(!result.isEmpty())return List.copyOf(result);
        return List.of(new Intent(Action.CONTINUE_ROLE_BRAIN,"No group-survival override applies; evaluate the profession-specific combat policy."));
    }
}
