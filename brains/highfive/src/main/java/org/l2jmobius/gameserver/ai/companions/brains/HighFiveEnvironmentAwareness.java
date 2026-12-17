package org.l2jmobius.gameserver.ai.companions.brains;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Environmental awareness policy for route safety and accidental-pull prevention.
 *
 * The adapter supplies nearby threat observations and route candidates. This
 * class does not read geodata, scan the world, calculate paths, or move actors.
 */
public final class HighFiveEnvironmentAwareness
{
    public enum Action
    {
        HOLD_POSITION, WAIT_FOR_OWNER, DEFEND_PARTY, AVOID_PULL,
        FOLLOW_SAFEST_ROUTE, DETOUR_AROUND_AGGRO, HOLD_FOR_SAFE_ROUTE,
        CONTINUE_NORMAL_POLICY
    }

    public static final class Threat
    {
        public final int objectId;
        public final int distance;
        public final int aggroRadius;
        public final boolean aggressive;
        public final boolean alreadyEngaged;
        public final boolean attackingOwner;
        public final boolean attackingParty;
        public final boolean visible;
        public final boolean boss;

        public Threat(int objectId, int distance, int aggroRadius, boolean aggressive,
            boolean alreadyEngaged, boolean attackingOwner, boolean attackingParty,
            boolean visible, boolean boss)
        {
            this.objectId=objectId;
            this.distance=Math.max(0,distance);
            this.aggroRadius=Math.max(0,aggroRadius);
            this.aggressive=aggressive;
            this.alreadyEngaged=alreadyEngaged;
            this.attackingOwner=attackingOwner;
            this.attackingParty=attackingParty;
            this.visible=visible;
            this.boss=boss;
        }

        public boolean isUnengagedAggroThreat()
        {
            return aggressive && !alreadyEngaged && visible && distance<=aggroRadius;
        }
    }

    /** A route is a candidate already validated as traversable by the adapter. */
    public static final class Route
    {
        public final int routeId;
        public final int length;
        public final int hazardLevel;
        public final int hostileExposure;
        public final int partySeparation;
        public final boolean crossesActiveCombat;
        public final boolean traversable;

        public Route(int routeId,int length,int hazardLevel,int hostileExposure,
            int partySeparation,boolean crossesActiveCombat,boolean traversable)
        {
            this.routeId=routeId;
            this.length=Math.max(0,length);
            this.hazardLevel=clamp(hazardLevel);
            this.hostileExposure=clamp(hostileExposure);
            this.partySeparation=Math.max(0,partySeparation);
            this.crossesActiveCombat=crossesActiveCombat;
            this.traversable=traversable;
        }
    }

    public static final class Snapshot
    {
        public final HighFiveProfessionBrain.Mode mode;
        public final boolean ownerAvailable;
        public final boolean partyUnderAttack;
        public final int preferredPartyDistance;
        public final List<Threat> threats;
        public final List<Route> routes;

        public Snapshot(HighFiveProfessionBrain.Mode mode,boolean ownerAvailable,
            boolean partyUnderAttack,int preferredPartyDistance,List<Threat> threats,List<Route> routes)
        {
            this.mode=Objects.requireNonNull(mode,"mode");
            this.ownerAvailable=ownerAvailable;
            this.partyUnderAttack=partyUnderAttack;
            this.preferredPartyDistance=Math.max(0,preferredPartyDistance);
            this.threats=List.copyOf(Objects.requireNonNull(threats,"threats"));
            this.routes=List.copyOf(Objects.requireNonNull(routes,"routes"));
        }
    }

    public static final class Intent
    {
        public final Action action;
        public final int riskScore;
        public final int selectedRouteId;
        public final List<Integer> nearbyThreatIds;
        public final String reason;

        private Intent(Action action,int riskScore,int selectedRouteId,List<Integer> nearbyThreatIds,String reason)
        {
            this.action=action;
            this.riskScore=riskScore;
            this.selectedRouteId=selectedRouteId;
            this.nearbyThreatIds=List.copyOf(nearbyThreatIds);
            this.reason=reason;
        }
    }

    private static final class ScoredRoute
    {
        private final Route route;
        private final int score;
        private ScoredRoute(Route route,int score){this.route=route;this.score=score;}
    }

    private HighFiveEnvironmentAwareness() {}

    public static Intent evaluate(Snapshot s)
    {
        Objects.requireNonNull(s,"snapshot");
        if(s.mode==HighFiveProfessionBrain.Mode.STAY)
            return intent(Action.HOLD_POSITION,0,-1,List.of(),"STAY is an absolute movement and pursuit override.");
        if(!s.ownerAvailable)
            return intent(Action.WAIT_FOR_OWNER,0,-1,List.of(),"Owner is unavailable; do not roam or seek new encounters.");

        List<Integer> unengagedAggro=new ArrayList<>();
        List<Integer> attackingParty=new ArrayList<>();
        int environmentalRisk=0;
        for(Threat t:s.threats)
        {
            if(t==null)continue;
            if(t.isUnengagedAggroThreat())
            {
                unengagedAggro.add(t.objectId);
                environmentalRisk+=t.boss?20:12;
            }
            if(t.attackingOwner || t.attackingParty)
                attackingParty.add(t.objectId);
        }
        unengagedAggro.sort(Integer::compareTo);
        attackingParty.sort(Integer::compareTo);

        if(s.partyUnderAttack || !attackingParty.isEmpty())
            return intent(Action.DEFEND_PARTY,Math.min(100,environmentalRisk+25),-1,attackingParty,
                "A reported hostile is attacking the owner or party; handle the active threat before moving through the area.");

        List<ScoredRoute> routes=new ArrayList<>();
        for(Route route:s.routes)
        {
            if(route==null || !route.traversable)continue;
            int score=route.hazardLevel*3+route.hostileExposure*2;
            score+=Math.min(30,route.length/500);
            score+=Math.min(40,Math.max(0,route.partySeparation-s.preferredPartyDistance)/100);
            if(route.crossesActiveCombat)score+=25;
            if(!unengagedAggro.isEmpty())score+=Math.min(24,unengagedAggro.size()*8);
            routes.add(new ScoredRoute(route,score));
        }
        routes.sort(Comparator.comparingInt((ScoredRoute r)->r.score)
            .thenComparingInt(r->r.route.length).thenComparingInt(r->r.route.routeId));

        if(routes.isEmpty())
        {
            if(!unengagedAggro.isEmpty())
                return intent(Action.AVOID_PULL,Math.min(100,environmentalRisk),-1,unengagedAggro,
                    "Unengaged aggressive mobs are inside their reported aggro radius and no traversable safe route is available.");
            return intent(Action.HOLD_FOR_SAFE_ROUTE,0,-1,List.of(),
                "No traversable route candidate was supplied; wait rather than inventing a path.");
        }

        ScoredRoute best=routes.get(0);
        if(best.score>=100)
            return intent(Action.HOLD_FOR_SAFE_ROUTE,Math.min(100,best.score),-1,unengagedAggro,
                "Every supplied route is too dangerous; wait for a safer route or a changed situation.");
        if(!unengagedAggro.isEmpty())
            return intent(Action.DETOUR_AROUND_AGGRO,Math.min(100,best.score+environmentalRisk),best.route.routeId,
                unengagedAggro,"Nearby unengaged aggressive mobs create an accidental-pull risk; choose the lowest-risk supplied detour.");
        return intent(Action.FOLLOW_SAFEST_ROUTE,best.score,best.route.routeId,List.of(),
            "Selected the safest traversable route using hazard, hostile exposure, party separation and combat-zone penalties.");
    }

    private static Intent intent(Action action,int risk,int routeId,List<Integer> threats,String reason)
    {
        return new Intent(action,Math.min(100,risk),routeId,threats,reason);
    }

    private static int clamp(int value){return Math.max(0,Math.min(100,value));}
}
