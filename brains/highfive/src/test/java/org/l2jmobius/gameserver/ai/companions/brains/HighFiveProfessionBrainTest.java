package org.l2jmobius.gameserver.ai.companions.brains;

import java.util.HashSet;
import java.util.Set;

public final class HighFiveProfessionBrainTest
{
    public static void main(String[] args)
    {
        var profiles = HighFiveProfessionBrain.profiles();
        check(profiles.size() == 36, "exactly 36 High Five third professions");
        Set<Integer> ids = new HashSet<>();
        for (var p : profiles) check(ids.add(p.classId), "unique class id " + p.classId);
        check(HighFiveProfessionBrain.profile(136).role == HighFiveProfessionBrain.Role.BUFFER, "Judicator support role");
        check(HighFiveProfessionBrain.profile(97).role == HighFiveProfessionBrain.Role.HEALER, "Cardinal healer role");
        check(HighFiveProfessionBrain.profile(90).role == HighFiveProfessionBrain.Role.TANK, "Phoenix Knight tank role");
        check(HighFiveProfessionBrain.profile(89).role == HighFiveProfessionBrain.Role.FRONTLINE, "Dreadnought hybrid frontline role");
        check(HighFiveProfessionBrain.profile(113).role == HighFiveProfessionBrain.Role.DAMAGE, "Titan is not a hate tank");
        check(HighFiveProfessionBrain.profile(131).role == HighFiveProfessionBrain.Role.DAMAGE, "Doombringer is not a hate tank");

        var healer = HighFiveProfessionBrain.decide(97, HighFiveProfessionBrain.Context.builder()
            .focus(true,true).inCombat(true).healing(true,false,false).ready(HighFiveProfessionBrain.Ability.HEAL_MAJOR).build());
        check(healer.get(0).action == HighFiveProfessionBrain.Action.EMERGENCY_HEAL, "healer prioritizes critical ally");
        check(healer.stream().noneMatch(i -> i.action == HighFiveProfessionBrain.Action.ATTACK_FOCUS), "healer does not join DD rotation while healing");

        var tank = HighFiveProfessionBrain.decide(90, HighFiveProfessionBrain.Context.builder()
            .threats(false,true,false,true).ready(HighFiveProfessionBrain.Ability.HATE_SINGLE).build());
        check(tank.get(0).action == HighFiveProfessionBrain.Action.INTERCEPT_THREAT, "tank intercepts threat to healer");

        var mage = HighFiveProfessionBrain.decide(94, HighFiveProfessionBrain.Context.builder()
            .threats(true,false,false,false).tank(true,false).build());
        check(mage.get(0).action == HighFiveProfessionBrain.Action.HANDOFF_THREAT_TO_TANK, "mage yields to ready tank");

        var archer = HighFiveProfessionBrain.decide(92, HighFiveProfessionBrain.Context.builder()
            .focus(true,true).targetGeometry(true,false,false).ready(HighFiveProfessionBrain.Ability.BOW_CONTROL).build());
        check(archer.get(0).action == HighFiveProfessionBrain.Action.KITE_FROM_THREAT, "archer restores range");

        var spoiler = HighFiveProfessionBrain.decide(118, HighFiveProfessionBrain.Context.builder()
            .focus(true,true).spoil(false,true).ready(HighFiveProfessionBrain.Ability.SWEEP).build());
        check(spoiler.get(0).action == HighFiveProfessionBrain.Action.SWEEP_CORPSE, "Fortune Seeker sweeps eligible corpse");

        var stay = HighFiveProfessionBrain.decide(88, HighFiveProfessionBrain.Context.builder()
            .mode(HighFiveProfessionBrain.Mode.STAY).build());
        check(stay.get(0).action == HighFiveProfessionBrain.Action.HOLD_POSITION, "STAY overrides class brain");

        var unknown = HighFiveProfessionBrain.decide(999, HighFiveProfessionBrain.Context.builder().build());
        check(unknown.get(0).action == HighFiveProfessionBrain.Action.WAIT, "unknown class safely falls back");

        System.out.println("PASS: " + profiles.size() + " profession profiles and all tactical smoke tests.");
    }
    private static void check(boolean ok, String label)
    {
        if (!ok) throw new AssertionError(label);
    }
}
