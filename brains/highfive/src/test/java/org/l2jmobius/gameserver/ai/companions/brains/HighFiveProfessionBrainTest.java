package org.l2jmobius.gameserver.ai.companions.brains;

import java.util.HashSet;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.Set;

public final class HighFiveProfessionBrainTest
{
    public static void main(String[] args)
    {
        check(HighFiveProfessionSkillProfile.professionCount() == 36, "skill profiles cover all 36 third professions");
        check(HighFiveProfessionSkillProfile.classTreeCount() == 103, "all 103 starting/first/second/third class trees are loaded");
        check(HighFiveProfessionSkillProfile.hasClassSkill(88, 8), "Duelist inherits Sonic Focus from Gladiator");
        check(HighFiveProfessionSkillProfile.hasClassSkill(88, 257), "Duelist inherits sword/blunt mastery from Warrior");
        check(HighFiveProfessionSkillProfile.isThirdClassSpecificSkill(88, 992), "Sonic Mastery is a Duelist-specific skill");
        check(!HighFiveProfessionSkillProfile.hasClassSkill(113, 992), "Titan cannot use Duelist Sonic Mastery");
        check(HighFiveProfessionSkillProfile.hasClassSkill(113, 139), "Titan inherits Guts from Destroyer");
        check(HighFiveProfessionSkillProfile.hasClassSkill(89, 361), "Dreadnought has Shock Blast");
        check(HighFiveProfessionSkillProfile.hasClassSkill(113, 777), "Titan has Demolition Impact");
        check(HighFiveProfessionSkillProfile.hasClassSkill(114, 776), "Grand Khavatari has Force of Destruction");
        check(HighFiveProfessionSkillProfile.hasClassSkill(97, 1553), "Cardinal has Chain Heal");
        check(HighFiveProfessionSkillProfile.hasClassSkill(117, 537), "Fortune Seeker has Spoil Bomb");
        check(HighFiveProfessionSkillProfile.canLearnFromTrainer(88, 345), "Duelist Sonic Rage is trainer-learned");
        check(HighFiveProfessionSkillProfile.canLearnFromForgottenScroll(88, 919), "Maximum Sonic Focus is Forgotten Scroll-learned");
        check(!HighFiveProfessionSkillProfile.canLearnFromTrainer(88, 919), "Maximum Sonic Focus is not a trainer skill");
        check(HighFiveProfessionSkillProfile.minimumLearnLevel(88, 919) == 83, "Maximum Sonic Focus learn level is 83");
        check(HighFiveProfessionSkillProfile.find(88, 919).orElseThrow().skillName().equals("Maximum Sonic Focus"), "skill profile preserves the exact High Five name");
        check(HighFiveSkillCatalog.binding(HighFiveProfessionBrain.Ability.DUELIST_COMBO).skills.stream().anyMatch(skill -> skill.id == 919 && skill.name.equals("Maximum Sonic Focus")), "skill catalog uses the exact Maximum Sonic Focus name");
        check(HighFiveProfessionSkillProfile.maximumSkillLevel(88, 8) == 8, "Duelist Sonic Focus max skill level is 8");
        check(HighFiveProfessionSkillProfile.hasClassSkill(90, 353), "Phoenix Knight has Shield Slam");
        check(!HighFiveProfessionSkillProfile.hasClassSkill(90, 352), "Phoenix Knight does not get Eva Templar Shield Bash");
        check(HighFiveProfessionSkillProfile.hasClassSkill(99, 352), "Eva Templar has Shield Bash");
        for (var profession : HighFiveProfessionBrain.profiles())
        {
            check(!HighFiveProfessionSkillProfile.skillsForClass(profession.classId).isEmpty(),
                profession.name + " has a populated inherited skill tree");
        }

        for (var binding : HighFiveSkillCatalog.all().values())
        {
            if (binding.kind == HighFiveSkillCatalog.BindingKind.SKILL_CANDIDATES)
            {
                for (var skill : binding.skills)
                {
                    check(!HighFiveProfessionSkillProfile.professionsWithSkill(skill.id).isEmpty(),
                        "catalog candidate " + skill.id + " exists in at least one profession tree");
                }
            }
        }

        // Runtime skill bridge: class eligibility, actual learning and cooldown are independent gates.
        final class MutableSkillState implements HighFiveSkillResolver.SkillState
        {
            private final Set<Integer> learned = new HashSet<>();
            private final Set<Integer> ready = new HashSet<>();
            public boolean isLearned(int id) { return learned.contains(id); }
            public boolean isReady(int id) { return ready.contains(id); }
        }
        var liveTankSkills = new MutableSkillState();
        liveTankSkills.learned.add(28); // Aggression
        var tankContextBuilder = HighFiveProfessionBrain.Context.builder().threats(false,true,false,true).liveSkills(90, liveTankSkills);
        var tankOnCooldown = HighFiveProfessionBrain.decide(90, tankContextBuilder.build());
        check(tankOnCooldown.stream().noneMatch(i -> i.ability == HighFiveProfessionBrain.Ability.HATE_SINGLE),
            "learned tank skill on cooldown is not offered as executable");
        liveTankSkills.ready.add(28);
        check(HighFiveSkillResolver.resolveReadySkillId(90, HighFiveProfessionBrain.Ability.HATE_SINGLE, liveTankSkills).orElse(-1) == 28,
            "tank resolves its actually learned and ready Aggression skill ID");
        check(!HighFiveSkillResolver.canExecute(94, HighFiveProfessionBrain.Ability.HATE_SINGLE, 28, liveTankSkills),
            "mage cannot execute a tank-only skill even if the runtime reports it learned");
        liveTankSkills.ready.remove(28);
        check(!HighFiveSkillResolver.canExecute(90, HighFiveProfessionBrain.Ability.HATE_SINGLE, 28, liveTankSkills),
            "cast-time revalidation rejects a skill that entered cooldown after planning");
        check(HighFiveSkillResolver.resolveReadySkillId(999, HighFiveProfessionBrain.Ability.HATE_SINGLE, liveTankSkills).isEmpty(),
            "unknown profession cannot resolve a skill");
        var nativeOnly = new MutableSkillState();
        var nativeBuilder = HighFiveProfessionBrain.Context.builder().liveSkills(88, nativeOnly);
        check(HighFiveProfessionBrain.decide(88, nativeBuilder.build()).stream()
            .noneMatch(i -> i.ability == HighFiveProfessionBrain.Ability.MAGIC_NUKE),
            "unlearned magic candidates are not exposed to the profession brain");

        // Situation-aware concrete skill selection.
        final class DetailedState implements HighFiveSkillSelector.DetailedSkillState
        {
            final Set<Integer> learned = new HashSet<>();
            final Set<Integer> ready = new HashSet<>();
            final Map<Integer,Integer> levels = new HashMap<>();
            final Map<Integer,Integer> costs = new HashMap<>();
            final Map<Integer,Integer> scores = new HashMap<>();
            final Map<Integer,Integer> minimumRanges = new HashMap<>();
            final Set<Integer> incompatibleWeapons = new HashSet<>();
            final Set<Integer> resistedTargets = new HashSet<>();
            final Set<Integer> activeEffects = new HashSet<>();
            final Map<String,Integer> activeEffectStrengths = new HashMap<>();
            final Map<Integer,Integer> candidateEffectStrength = new HashMap<>();
            final Map<Integer,Integer> minimumHp = new HashMap<>();
            final Map<Integer,Integer> maximumHp = new HashMap<>();
            boolean totemGroupOccupied;
            public boolean isLearned(int id) { return learned.contains(id); }
            public boolean isReady(int id) { return ready.contains(id); }
            public int learnedLevel(int id) { return levels.getOrDefault(id, 1); }
            public int mpCost(int id, int level) { return costs.getOrDefault(id, 10); }
            public int minRange(int id, int level) { return minimumRanges.getOrDefault(id, 0); }
            public int maxRange(int id, int level) { return 2000; }
            public int minimumHpPercent(int id, int level) { return minimumHp.getOrDefault(id, 0); }
            public int maximumHpPercent(int id, int level) { return maximumHp.getOrDefault(id, 100); }
            public boolean weaponCompatible(int id, HighFiveProfessionBrain.Weapon weapon) { return !incompatibleWeapons.contains(id); }
            public boolean targetEligible(int id) { return true; }
            public boolean targetResistantOrImmune(int id) { return resistedTargets.contains(id); }
            public boolean conditionsSatisfied(int id) { return true; }
            public int effectivenessScore(int id, int level) { return scores.getOrDefault(id, 0); }
            public String effectGroup(int id) { return activeEffects.contains(id) ? "BUFF_SLOT" : null; }
            public int activeEffectStrengthForGroup(String group) { return activeEffectStrengths.getOrDefault(group, 0); }
            public int effectStrength(int id) { return candidateEffectStrength.getOrDefault(id, 1); }
            public boolean exclusiveGroupOccupied(String group, int id) { return group.equals("FIST_TOTEM") && totemGroupOccupied; }
        }
        var selectorState = new DetailedState();
        var bowCandidates = HighFiveSkillCatalog.binding(HighFiveProfessionBrain.Ability.BOW_ATTACK).skills;
        int expectedBowSkill = -1;
        int lowerBowSkill = -1;
        int nextScore = 1;
        for (var candidate : bowCandidates)
        {
            if (HighFiveProfessionSkillProfile.hasClassSkill(92, candidate.id))
            {
                selectorState.learned.add(candidate.id);
                selectorState.ready.add(candidate.id);
                selectorState.scores.put(candidate.id, nextScore++);
                if (lowerBowSkill < 0) lowerBowSkill = candidate.id;
                expectedBowSkill = candidate.id;
            }
        }
        check(expectedBowSkill > 0 && lowerBowSkill > 0, "Sagittarius has catalogued learned bow candidates");
        var bowSituation = new HighFiveSkillSelector.Situation(100, 500, 50, 700,
            HighFiveProfessionBrain.Weapon.BOW, true);
        var selectedBow = HighFiveSkillSelector.select(92, HighFiveProfessionBrain.Ability.BOW_ATTACK,
            bowSituation, selectorState).orElseThrow();
        check(selectedBow.skillId == expectedBowSkill, "selector chooses the most effective eligible bow candidate");
        check(HighFiveSkillSelector.revalidate(92, HighFiveProfessionBrain.Ability.BOW_ATTACK,
            selectedBow.skillId, bowSituation, selectorState), "selected skill passes immediate pre-cast revalidation");
        selectorState.ready.remove(expectedBowSkill);
        var fallbackBow = HighFiveSkillSelector.select(92, HighFiveProfessionBrain.Ability.BOW_ATTACK,
            bowSituation, selectorState).orElseThrow();
        selectorState.ready.add(expectedBowSkill);
        check(HighFiveSkillSelector.revalidate(92, HighFiveProfessionBrain.Ability.BOW_ATTACK,
            fallbackBow.skillId, bowSituation, selectorState),
            "cast-time validation accepts the selected candidate even if a higher-ranked alternative becomes ready");
        selectorState.ready.remove(selectedBow.skillId);
        check(!HighFiveSkillSelector.revalidate(92, HighFiveProfessionBrain.Ability.BOW_ATTACK,
            selectedBow.skillId, bowSituation, selectorState), "pre-cast revalidation rejects a skill that entered cooldown");

        selectorState.ready.add(expectedBowSkill);
        selectorState.learned.forEach(id -> selectorState.costs.put(id, 100));
        check(HighFiveSkillSelector.select(92, HighFiveProfessionBrain.Ability.BOW_ATTACK,
            new HighFiveSkillSelector.Situation(100, 120, 30, 700, HighFiveProfessionBrain.Weapon.BOW, true),
            selectorState).isEmpty(), "selector preserves the configured MP reserve");
        selectorState.costs.clear();
        selectorState.learned.forEach(id -> selectorState.minimumRanges.put(id, 800));
        check(HighFiveSkillSelector.select(92, HighFiveProfessionBrain.Ability.BOW_ATTACK,
            bowSituation, selectorState).isEmpty(), "selector rejects skills outside their minimum range");
        selectorState.minimumRanges.clear();
        selectorState.learned.forEach(id -> selectorState.minimumHp.put(id, 60));
        check(HighFiveSkillSelector.select(92, HighFiveProfessionBrain.Ability.BOW_ATTACK,
            new HighFiveSkillSelector.Situation(40, 500, 50, 700, HighFiveProfessionBrain.Weapon.BOW, true),
            selectorState).isEmpty(), "selector respects skill-specific HP safety thresholds");
        selectorState.minimumHp.clear();
        selectorState.resistedTargets.addAll(selectorState.learned);
        check(HighFiveSkillSelector.select(92, HighFiveProfessionBrain.Ability.BOW_ATTACK,
            bowSituation, selectorState).isEmpty(), "selector rejects skills against resistant or immune targets");
        selectorState.resistedTargets.clear();
        selectorState.incompatibleWeapons.addAll(selectorState.learned);
        check(HighFiveSkillSelector.select(92, HighFiveProfessionBrain.Ability.BOW_ATTACK,
            bowSituation, selectorState).isEmpty(), "selector rejects weapon-incompatible skills");
        selectorState.incompatibleWeapons.clear();
        selectorState.activeEffects.addAll(selectorState.learned);
        selectorState.activeEffectStrengths.put("BUFF_SLOT", 5);
        selectorState.learned.forEach(id -> selectorState.candidateEffectStrength.put(id, 3));
        check(HighFiveSkillSelector.select(92, HighFiveProfessionBrain.Ability.BOW_ATTACK,
            bowSituation, selectorState).isEmpty(), "selector does not replace a stronger active effect");

        var totemState = new DetailedState();
        int learnedDamageTotem = HighFiveSkillCatalog.binding(HighFiveProfessionBrain.Ability.FIST_TOTEM_DAMAGE).skills.stream()
            .mapToInt(skill -> skill.id).filter(id -> HighFiveProfessionSkillProfile.hasClassSkill(114, id)).findFirst().orElse(-1);
        check(learnedDamageTotem > 0, "Grand Khavatari has a catalogued damage totem");
        totemState.learned.add(learnedDamageTotem);
        totemState.ready.add(learnedDamageTotem);
        totemState.totemGroupOccupied = true;
        check(HighFiveSkillSelector.select(114, HighFiveProfessionBrain.Ability.FIST_TOTEM_DAMAGE,
            new HighFiveSkillSelector.Situation(90, 500, 50, 0, HighFiveProfessionBrain.Weapon.FIST, false),
            totemState).isEmpty(), "selector blocks a second totem while the exclusive totem group is occupied");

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

        var defensiveTotem = HighFiveProfessionBrain.decide(114, HighFiveProfessionBrain.Context.builder()
            .hp(30).ready(HighFiveProfessionBrain.Ability.FIST_TOTEM_DEFENCE, HighFiveProfessionBrain.Ability.FIST_TOTEM_DAMAGE).build());
        check(defensiveTotem.stream().anyMatch(i -> i.ability == HighFiveProfessionBrain.Ability.FIST_TOTEM_DEFENCE), "low-health Khavatari selects defensive totem");
        check(defensiveTotem.stream().noneMatch(i -> i.ability == HighFiveProfessionBrain.Ability.FIST_TOTEM_DAMAGE), "Khavatari never requests both exclusive totems");

        var safeTotem = HighFiveProfessionBrain.decide(114, HighFiveProfessionBrain.Context.builder()
            .hp(90).ready(HighFiveProfessionBrain.Ability.FIST_TOTEM_DEFENCE, HighFiveProfessionBrain.Ability.FIST_TOTEM_DAMAGE).build());
        check(safeTotem.stream().anyMatch(i -> i.ability == HighFiveProfessionBrain.Ability.FIST_TOTEM_DAMAGE), "healthy Khavatari selects damage totem");
        check(safeTotem.stream().noneMatch(i -> i.ability == HighFiveProfessionBrain.Ability.FIST_TOTEM_DEFENCE), "healthy Khavatari avoids defensive totem");

        var titan = HighFiveProfessionBrain.decide(113, HighFiveProfessionBrain.Context.builder()
            .hp(25).ready(HighFiveProfessionBrain.Ability.TITAN_GUTS, HighFiveProfessionBrain.Ability.TITAN_FRENZY).build());
        check(titan.stream().anyMatch(i -> i.ability == HighFiveProfessionBrain.Ability.TITAN_GUTS), "Titan selects emergency defence at low HP");
        check(titan.stream().noneMatch(i -> i.ability == HighFiveProfessionBrain.Ability.TITAN_FRENZY), "Titan does not request Frenzy below safe HP");

        var noAoe = HighFiveProfessionBrain.decide(89, HighFiveProfessionBrain.Context.builder()
            .focus(true,true).nearbyEnemies(1).ready(HighFiveProfessionBrain.Ability.POLEARM_AOE).build());
        check(noAoe.stream().noneMatch(i -> i.ability == HighFiveProfessionBrain.Ability.POLEARM_AOE), "Dreadnought avoids polearm AoE against one enemy");

        var daggerFinish = HighFiveProfessionBrain.decide(93, HighFiveProfessionBrain.Context.builder()
            .focus(true,true).targetHp(15).ready(HighFiveProfessionBrain.Ability.DAGGER_FINISHER).build());
        check(daggerFinish.get(0).ability == HighFiveProfessionBrain.Ability.DAGGER_FINISHER, "dagger uses finisher on weakened target");

        var healerThreat = new HighFiveTargetSelector.Candidate(10,true,true,false,true,false,false,false,false,500);
        var markedBoss = new HighFiveTargetSelector.Candidate(20,true,false,false,false,true,true,true,false,1000);
        var ordinary = new HighFiveTargetSelector.Candidate(30,true,false,false,false,false,false,false,false,100);
        var rankedTank = HighFiveTargetSelector.rank(90,List.of(markedBoss,ordinary,healerThreat));
        check(rankedTank.get(0).objectId == 10, "tank prioritizes an enemy attacking the healer over the owner's mark");
        var rankedDamage = HighFiveTargetSelector.rank(88,List.of(ordinary,markedBoss,healerThreat));
        check(rankedDamage.get(0).objectId == 20, "damage class respects owner's marked target");
        var rankedSupport = HighFiveTargetSelector.rank(97,List.of(healerThreat,markedBoss));
        check(rankedSupport.isEmpty(), "healer does not independently acquire damage targets");
        var ineligible = new HighFiveTargetSelector.Candidate(40,false,true,true,true,true,true,true,true,0);
        check(HighFiveTargetSelector.rank(90,List.of(ineligible)).isEmpty(), "ineligible targets are always excluded");

        var staySituation = HighFiveCombatSituationPlanner.evaluate(90,
            HighFiveCombatSituationPlanner.Situation.builder().mode(HighFiveProfessionBrain.Mode.STAY)
                .ownerAlive(false).ownerDistance(9000).build());
        check(staySituation.get(0).action == HighFiveCombatSituationPlanner.Action.HOLD_POSITION,
            "STAY overrides owner and regroup rules");

        var environmentOwnerUnavailable = HighFiveCombatSituationPlanner.evaluate(88,
            HighFiveCombatSituationPlanner.Situation.builder().ownerAlive(false).inCombat(true).build());
        check(environmentOwnerUnavailable.get(0).action == HighFiveCombatSituationPlanner.Action.WAIT_FOR_OWNER,
            "companion does not roam when owner is unavailable");

        var tankHolds = HighFiveCombatSituationPlanner.evaluate(90,
            HighFiveCombatSituationPlanner.Situation.builder().ownerDistance(5000).leashDistance(2500)
                .inCombat(true).threats(false,true,true).build());
        check(tankHolds.get(0).action == HighFiveCombatSituationPlanner.Action.HOLD_FOR_PARTY,
            "tank does not abandon threatened party to chase owner");

        var ddRegroups = HighFiveCombatSituationPlanner.evaluate(88,
            HighFiveCombatSituationPlanner.Situation.builder().ownerDistance(5000).leashDistance(2500)
                .inCombat(true).safeToDisengage(true).build());
        check(ddRegroups.get(0).action == HighFiveCombatSituationPlanner.Action.DISENGAGE_AND_REGROUP,
            "damage dealer regroups beyond leash when safe");

        var lowHpRetreat = HighFiveCombatSituationPlanner.evaluate(92,
            HighFiveCombatSituationPlanner.Situation.builder().hp(10).threats(true,false,false).build());
        check(lowHpRetreat.get(0).action == HighFiveCombatSituationPlanner.Action.RETREAT_TO_SAFE_RANGE,
            "ranged damage dealer retreats at critical HP under threat");

        var lowMpWait = HighFiveCombatSituationPlanner.evaluate(94,
            HighFiveCombatSituationPlanner.Situation.builder().mp(5).build());
        check(lowMpWait.get(0).action == HighFiveCombatSituationPlanner.Action.WAIT_FOR_RECOVERY,
            "mage stops optional skill rotation at exhausted MP");

        var normalCombat = HighFiveCombatSituationPlanner.evaluate(114,
            HighFiveCombatSituationPlanner.Situation.builder().inCombat(true).hp(80).mp(50).build());
        check(normalCombat.get(0).action == HighFiveCombatSituationPlanner.Action.CONTINUE_ROLE_BRAIN,
            "normal situation returns control to profession brain");


        var coordinated = HighFivePartyCoordinator.coordinate(new HighFivePartyCoordinator.Snapshot(
            1,true,false,true,
            List.of(
                new HighFivePartyCoordinator.Member(10,90,true,90,80,0,false,false,false,false),
                new HighFivePartyCoordinator.Member(11,97,true,95,80,0,false,false,false,false),
                new HighFivePartyCoordinator.Member(12,88,true,80,70,0,false,false,false,false),
                new HighFivePartyCoordinator.Member(13,92,true,75,70,0,false,false,false,true)),
            List.of(
                new HighFivePartyCoordinator.Enemy(201,true,false,true,false,true,false,70,false),
                new HighFivePartyCoordinator.Enemy(202,true,true,false,false,false,true,90,true))));
        check(coordinated.size()==4, "coordinator returns one assignment per member");
        check(coordinated.get(0).action==HighFivePartyCoordinator.Action.TANK_ASSIGNED_THREAT
            && coordinated.get(0).targetObjectId==201, "dedicated tank owns healer threat");
        check(coordinated.get(2).targetObjectId==202, "DD focuses marked boss rather than tank's intercepted threat");
        check(coordinated.get(3).action==HighFivePartyCoordinator.Action.ATTACK_ASSIGNED_TARGET
            && !coordinated.get(3).aoeAllowed, "AoE is suppressed when allies are inside its area");

        var duplicateHeal = HighFivePartyCoordinator.coordinate(new HighFivePartyCoordinator.Snapshot(
            1,true,false,true,
            List.of(
                new HighFivePartyCoordinator.Member(10,97,true,90,80,0,false,false,false,false),
                new HighFivePartyCoordinator.Member(11,105,true,90,80,0,false,false,false,false),
                new HighFivePartyCoordinator.Member(12,88,true,8,50,0,true,false,false,false)),
            List.of()));
        long emergencyReservations=duplicateHeal.stream()
            .filter(a -> a.action==HighFivePartyCoordinator.Action.HEAL_CRITICAL_ALLY && a.supportTargetObjectId==12).count();
        check(emergencyReservations==1, "only one healer reserves emergency support for the same ally");

        var fallbackFrontline = HighFivePartyCoordinator.coordinate(new HighFivePartyCoordinator.Snapshot(
            1,true,false,true,
            List.of(new HighFivePartyCoordinator.Member(20,89,true,80,70,0,false,false,false,false)),
            List.of(new HighFivePartyCoordinator.Enemy(301,true,false,false,true,true,false,80,false))));
        check(fallbackFrontline.get(0).action==HighFivePartyCoordinator.Action.FRONTLINE_INTERCEPT,
            "Dreadnought intercepts when no dedicated tank is present");

        var deathRecovery = HighFivePartyCoordinator.coordinate(new HighFivePartyCoordinator.Snapshot(
            1,true,true,true,
            List.of(
                new HighFivePartyCoordinator.Member(10,90,true,80,70,0,false,false,false,false),
                new HighFivePartyCoordinator.Member(11,88,true,70,70,0,false,false,false,false),
                new HighFivePartyCoordinator.Member(12,97,false,0,0,0,false,false,false,false)),
            List.of()));
        check(deathRecovery.get(0).action==HighFivePartyCoordinator.Action.PROTECT_PARTY,
            "tank protects the group during safe revive window");
        check(deathRecovery.get(2).action==HighFivePartyCoordinator.Action.HOLD_FOR_REVIVE,
            "dead member receives revive-priority assignment");


        var memory = new HighFiveTacticalMemory();
        memory.record(new HighFiveTacticalMemory.Observation(HighFiveTacticalMemory.EncounterType.RAID_BOSS,
            HighFiveTacticalMemory.Outcome.ABILITY_RESISTED,HighFiveProfessionBrain.Ability.MAGIC_CONTROL,29001));
        memory.record(new HighFiveTacticalMemory.Observation(HighFiveTacticalMemory.EncounterType.RAID_BOSS,
            HighFiveTacticalMemory.Outcome.ABILITY_RESISTED,HighFiveProfessionBrain.Ability.MAGIC_CONTROL,29001));
        memory.record(new HighFiveTacticalMemory.Observation(HighFiveTacticalMemory.EncounterType.RAID_BOSS,
            HighFiveTacticalMemory.Outcome.TARGET_ESCAPED,null,29001));
        memory.record(new HighFiveTacticalMemory.Observation(HighFiveTacticalMemory.EncounterType.RAID_BOSS,
            HighFiveTacticalMemory.Outcome.TARGET_ESCAPED,null,29001));
        memory.record(new HighFiveTacticalMemory.Observation(HighFiveTacticalMemory.EncounterType.RAID_BOSS,
            HighFiveTacticalMemory.Outcome.COMPANION_DIED,null,29001));
        memory.record(new HighFiveTacticalMemory.Observation(HighFiveTacticalMemory.EncounterType.RAID_BOSS,
            HighFiveTacticalMemory.Outcome.RESOURCE_EXHAUSTED,null,29001));
        var learned = memory.advise(HighFiveTacticalMemory.EncounterType.RAID_BOSS,29001);
        check(learned.stream().anyMatch(a -> a.advice==HighFiveTacticalMemory.Advice.SUPPRESS_REPEATEDLY_RESISTED_ABILITY
            && a.ability==HighFiveProfessionBrain.Ability.MAGIC_CONTROL), "memory suppresses repeatedly resisted ability");
        check(learned.stream().anyMatch(a -> a.advice==HighFiveTacticalMemory.Advice.PRIORITIZE_CONTROL_AND_STICKINESS),
            "memory adapts after repeated target escapes");
        check(learned.stream().anyMatch(a -> a.advice==HighFiveTacticalMemory.Advice.INCREASE_DEFENSIVE_CAUTION),
            "memory increases caution after companion death");
        check(learned.stream().anyMatch(a -> a.advice==HighFiveTacticalMemory.Advice.CONSERVE_MP_AND_OPTIONAL_SKILLS),
            "memory conserves resources after MP exhaustion");
        check(memory.advise(HighFiveTacticalMemory.EncounterType.ORDINARY,29001).get(0).advice
            ==HighFiveTacticalMemory.Advice.CONTINUE_NORMAL_POLICY, "memory isolates unrelated encounter types");

        var interruptedMemory = new HighFiveTacticalMemory();
        for(int i=0;i<2;i++)
            interruptedMemory.record(new HighFiveTacticalMemory.Observation(HighFiveTacticalMemory.EncounterType.ELITE,
                HighFiveTacticalMemory.Outcome.ABILITY_INTERRUPTED,HighFiveProfessionBrain.Ability.MAGIC_NUKE,0));
        check(interruptedMemory.advise(HighFiveTacticalMemory.EncounterType.ELITE,0).stream()
            .anyMatch(a -> a.advice==HighFiveTacticalMemory.Advice.CHANGE_SKILL_TIMING),
            "memory recommends timing change after repeated interruptions");

        var boundedMemory = new HighFiveTacticalMemory();
        for(int i=0;i<140;i++)
            boundedMemory.record(new HighFiveTacticalMemory.Observation(HighFiveTacticalMemory.EncounterType.PLAYER,
                HighFiveTacticalMemory.Outcome.ENCOUNTER_WON,null,0));
        check(boundedMemory.size()==128 && boundedMemory.observations().size()==128,
            "tactical memory remains bounded");


        var normalEncounter = HighFiveEncounterDecisionEngine.evaluate(HighFiveEncounterDecisionEngine.Snapshot.builder()
            .enemyCount(2).partyLiving(4).partyPower(400).enemyPower(250).averageHp(90).minimumHp(75).build());
        check(normalEncounter.get(0).decision==HighFiveEncounterDecisionEngine.Decision.ENGAGE,
            "balanced encounter permits engagement");

        var overwhelmingEnemy = HighFiveEncounterDecisionEngine.evaluate(HighFiveEncounterDecisionEngine.Snapshot.builder()
            .enemyCount(4).partyLiving(3).partyPower(300).enemyPower(600).averageHp(30).minimumHp(20).build());
        check(overwhelmingEnemy.get(0).decision==HighFiveEncounterDecisionEngine.Decision.RETREAT_TO_SAFE_POINT,
            "much stronger enemy triggers safe retreat");

        var noEscape = HighFiveEncounterDecisionEngine.evaluate(HighFiveEncounterDecisionEngine.Snapshot.builder()
            .enemyCount(6).partyLiving(3).partyPower(200).enemyPower(500).minimumHp(20).averageHp(30)
            .partyThreatened(true).safeEscapeRoute(false).build());
        check(noEscape.get(0).decision==HighFiveEncounterDecisionEngine.Decision.PROTECT_PARTY,
            "critical risk without an escape route switches to party protection");


        var criticalNoEscape = HighFiveEncounterDecisionEngine.evaluate(HighFiveEncounterDecisionEngine.Snapshot.builder()
            .enemyCount(5).partyLiving(3).partyPower(200).enemyPower(600).minimumHp(5).averageHp(25)
            .safeEscapeRoute(false).build());
        check(criticalNoEscape.get(0).decision==HighFiveEncounterDecisionEngine.Decision.PROTECT_PARTY,
            "critical HP never orders retreat through an unavailable escape route");

        var exhausted = HighFiveEncounterDecisionEngine.evaluate(HighFiveEncounterDecisionEngine.Snapshot.builder()
            .enemyCount(1).partyLiving(4).averageHp(90).minimumHp(80).averageMp(5).partyPower(400).enemyPower(100).build());
        check(exhausted.get(0).decision==HighFiveEncounterDecisionEngine.Decision.HOLD_FOR_RECOVERY,
            "low MP with low pressure pauses for recovery");

        var hazard = HighFiveEncounterDecisionEngine.evaluate(HighFiveEncounterDecisionEngine.Snapshot.builder()
            .enemyCount(2).partyLiving(3).partyPower(300).enemyPower(280).environmentalHazard(true)
            .minimumHp(55).averageHp(70).build());
        check(hazard.get(0).decision==HighFiveEncounterDecisionEngine.Decision.ENGAGE_CAUTIOUSLY,
            "environmental hazard raises caution");

        var stayEncounter = HighFiveEncounterDecisionEngine.evaluate(HighFiveEncounterDecisionEngine.Snapshot.builder()
            .mode(HighFiveProfessionBrain.Mode.STAY).ownerAvailable(false).enemyCount(10).build());
        check(stayEncounter.get(0).decision==HighFiveEncounterDecisionEngine.Decision.HOLD_POSITION,
            "STAY overrides every encounter risk");

        var ownerMissing = HighFiveEncounterDecisionEngine.evaluate(HighFiveEncounterDecisionEngine.Snapshot.builder()
            .ownerAvailable(false).enemyCount(3).build());
        check(ownerMissing.get(0).decision==HighFiveEncounterDecisionEngine.Decision.WAIT_FOR_OWNER,
            "encounter evaluator does not roam without owner");

        var bossCaution = HighFiveEncounterDecisionEngine.evaluate(HighFiveEncounterDecisionEngine.Snapshot.builder()
            .boss(true).enemyCount(1).partyLiving(5).partyPower(500).enemyPower(200).build());
        check(bossCaution.get(0).decision==HighFiveEncounterDecisionEngine.Decision.ENGAGE_CAUTIOUSLY,
            "boss receives cautious engagement even when party is strong");

        var memoryCaution = HighFiveEncounterDecisionEngine.evaluate(HighFiveEncounterDecisionEngine.Snapshot.builder()
            .memoryAdvisesCaution(true).enemyCount(1).partyLiving(5).partyPower(500).enemyPower(100).build());
        check(memoryCaution.get(0).riskScore>0,"tactical-memory caution contributes to encounter risk");


        var safeRoutes = HighFiveEnvironmentAwareness.evaluate(new HighFiveEnvironmentAwareness.Snapshot(
            HighFiveProfessionBrain.Mode.ASSIST,true,false,900,List.of(),
            List.of(
                new HighFiveEnvironmentAwareness.Route(10,1800,60,30,1200,false,true),
                new HighFiveEnvironmentAwareness.Route(11,2600,5,5,950,false,true),
                new HighFiveEnvironmentAwareness.Route(12,500,0,0,500,false,false))));
        check(safeRoutes.action==HighFiveEnvironmentAwareness.Action.FOLLOW_SAFEST_ROUTE
            && safeRoutes.selectedRouteId==11,"environment evaluator selects lowest-risk traversable route");

        var aggroDetour = HighFiveEnvironmentAwareness.evaluate(new HighFiveEnvironmentAwareness.Snapshot(
            HighFiveProfessionBrain.Mode.ASSIST,true,false,900,
            List.of(new HighFiveEnvironmentAwareness.Threat(501,350,500,true,false,false,false,true,false)),
            List.of(new HighFiveEnvironmentAwareness.Route(20,1200,0,0,900,false,true),
                new HighFiveEnvironmentAwareness.Route(21,1900,0,0,900,false,true))));
        check(aggroDetour.action==HighFiveEnvironmentAwareness.Action.DETOUR_AROUND_AGGRO
            && aggroDetour.nearbyThreatIds.contains(501),"unengaged aggressive mob triggers pull-avoidance detour");

        var defendParty = HighFiveEnvironmentAwareness.evaluate(new HighFiveEnvironmentAwareness.Snapshot(
            HighFiveProfessionBrain.Mode.ASSIST,true,false,900,
            List.of(new HighFiveEnvironmentAwareness.Threat(502,100,500,true,true,false,true,true,false)),
            List.of()));
        check(defendParty.action==HighFiveEnvironmentAwareness.Action.DEFEND_PARTY,
            "party threat takes priority over route planning");

        var noRoute = HighFiveEnvironmentAwareness.evaluate(new HighFiveEnvironmentAwareness.Snapshot(
            HighFiveProfessionBrain.Mode.ASSIST,true,false,900,List.of(),
            List.of(new HighFiveEnvironmentAwareness.Route(30,500,100,100,500,true,true))));
        check(noRoute.action==HighFiveEnvironmentAwareness.Action.HOLD_FOR_SAFE_ROUTE,
            "dangerous route is rejected rather than followed");

        var stayEnvironment = HighFiveEnvironmentAwareness.evaluate(new HighFiveEnvironmentAwareness.Snapshot(
            HighFiveProfessionBrain.Mode.STAY,false,true,0,List.of(),List.of()));
        check(stayEnvironment.action==HighFiveEnvironmentAwareness.Action.HOLD_POSITION,
            "STAY overrides environment and threat observations");

        var envAwarenessOwnerMissing = HighFiveEnvironmentAwareness.evaluate(new HighFiveEnvironmentAwareness.Snapshot(
            HighFiveProfessionBrain.Mode.ASSIST,false,false,0,List.of(),List.of()));
        check(envAwarenessOwnerMissing.action==HighFiveEnvironmentAwareness.Action.WAIT_FOR_OWNER,
            "environment evaluator does not roam while owner is unavailable");

        var mobOutsideAggro = HighFiveEnvironmentAwareness.evaluate(new HighFiveEnvironmentAwareness.Snapshot(
            HighFiveProfessionBrain.Mode.ASSIST,true,false,900,
            List.of(new HighFiveEnvironmentAwareness.Threat(503,900,500,true,false,false,false,true,false)),
            List.of(new HighFiveEnvironmentAwareness.Route(40,1000,0,0,900,false,true))));
        check(mobOutsideAggro.action==HighFiveEnvironmentAwareness.Action.FOLLOW_SAFEST_ROUTE
            && mobOutsideAggro.nearbyThreatIds.isEmpty(),"mob outside aggro radius does not cause false pull warning");

        var movementMembers = List.of(
            new HighFivePartyMovementPlanner.Member(40, 90, true, true, 300, 0, true),
            new HighFivePartyMovementPlanner.Member(41, 97, true, true, 250, 0, true),
            new HighFivePartyMovementPlanner.Member(42, 88, true, true, 350, 0, true));
        var movementSlots = List.of(
            new HighFivePartyMovementPlanner.Slot(1, HighFiveProfessionBrain.Role.TANK, 100, 100, true, true),
            new HighFivePartyMovementPlanner.Slot(2, HighFiveProfessionBrain.Role.HEALER, 200, 100, true, true),
            new HighFivePartyMovementPlanner.Slot(3, HighFiveProfessionBrain.Role.DAMAGE, 300, 100, true, true),
            new HighFivePartyMovementPlanner.Slot(4, HighFiveProfessionBrain.Role.DAMAGE, 50, 50, false, true));
        var movement = HighFivePartyMovementPlanner.evaluate(new HighFivePartyMovementPlanner.Snapshot(
            HighFiveProfessionBrain.Mode.LEAD, true, false, true, false, false, false, 2500, 1200,
            movementMembers, movementSlots));
        check(movement.formation == HighFivePartyMovementPlanner.Formation.DEFENSIVE_WEDGE,
            "LEAD mode selects a defensive wedge while travelling");
        check(movement.assignments.size() == 3
            && movement.assignments.stream().allMatch(a -> a.action == HighFivePartyMovementPlanner.Action.MOVE_TO_SLOT),
            "living companions receive formation assignments");
        check(movement.assignments.get(0).slotId == 1 && movement.assignments.get(1).slotId == 2,
            "tank and healer receive role-matched slots");
        check(movement.assignments.stream().map(a -> a.slotId).distinct().count() == 3,
            "formation never assigns the same slot twice");
        check(movement.assignments.stream().noneMatch(a -> a.slotId == 4),
            "unsafe-to-reach slot is never assigned");

        var stayMovement = HighFivePartyMovementPlanner.evaluate(new HighFivePartyMovementPlanner.Snapshot(
            HighFiveProfessionBrain.Mode.STAY, false, true, true, true, true, false, 100, 100,
            movementMembers, movementSlots));
        check(stayMovement.formation == HighFivePartyMovementPlanner.Formation.STAY_IN_PLACE
            && stayMovement.assignments.stream().allMatch(a -> a.action == HighFivePartyMovementPlanner.Action.HOLD_POSITION),
            "STAY overrides movement, combat and owner availability");
        var missingOwnerMovement = HighFivePartyMovementPlanner.evaluate(new HighFivePartyMovementPlanner.Snapshot(
            HighFiveProfessionBrain.Mode.ASSIST, false, false, true, false, false, false, 1000, 500,
            movementMembers, movementSlots));
        check(missingOwnerMovement.assignments.stream()
            .allMatch(a -> a.action == HighFivePartyMovementPlanner.Action.WAIT_FOR_OWNER),
            "party does not roam when owner is unavailable");
        var combatMovement = HighFivePartyMovementPlanner.evaluate(new HighFivePartyMovementPlanner.Snapshot(
            HighFiveProfessionBrain.Mode.ASSIST, true, true, true, false, false, false, 1000, 500,
            movementMembers, movementSlots));
        check(combatMovement.formation == HighFivePartyMovementPlanner.Formation.DEFER_TO_COMBAT,
            "out-of-combat formation planner defers during combat");
        var rearGuard = HighFivePartyMovementPlanner.evaluate(new HighFivePartyMovementPlanner.Snapshot(
            HighFiveProfessionBrain.Mode.FOLLOW, true, false, true, false, false, true, 2500, 500,
            List.of(new HighFivePartyMovementPlanner.Member(50, 92, true, true, 300, 1800, true)),
            movementSlots));
        check(rearGuard.formation == HighFivePartyMovementPlanner.Formation.HOLD_FOR_REAR_GUARD,
            "group waits for a trailing member when safe");
        var returnLeash = HighFivePartyMovementPlanner.evaluate(new HighFivePartyMovementPlanner.Snapshot(
            HighFiveProfessionBrain.Mode.FOLLOW, true, false, true, false, false, false, 1000, 500,
            List.of(new HighFivePartyMovementPlanner.Member(60, 88, true, true, 1800, 0, true)),
            movementSlots));
        check(returnLeash.assignments.get(0).action == HighFivePartyMovementPlanner.Action.RETURN_TO_OWNER,
            "member outside leash returns to owner");
        var noSafeSlot = HighFivePartyMovementPlanner.evaluate(new HighFivePartyMovementPlanner.Snapshot(
            HighFiveProfessionBrain.Mode.FOLLOW, true, false, false, false, false, false, 2500, 1000,
            movementMembers, List.of(new HighFivePartyMovementPlanner.Slot(
                99, HighFiveProfessionBrain.Role.DAMAGE, 100, 100, true, false))));
        check(noSafeSlot.assignments.stream()
            .allMatch(a -> a.action == HighFivePartyMovementPlanner.Action.WAIT_FOR_PARTY),
            "planner waits rather than assigning unsafe or duplicate slots");

        check(HighFiveSkillCatalog.all().size() == HighFiveProfessionBrain.Ability.values().length,
            "every symbolic ability has an explicit skill binding classification");
        check(java.util.Arrays.stream(HighFiveSkillCatalog.binding(HighFiveProfessionBrain.Ability.HATE_SINGLE).skillIds())
            .anyMatch(id -> id == 286), "Provoke is mapped to High Five skill 286");
        check(java.util.Arrays.stream(HighFiveSkillCatalog.binding(HighFiveProfessionBrain.Ability.HATE_AREA).skillIds())
            .anyMatch(id -> id == 286), "Provoke is available to the Dreadnought area-hate selector");
        check(java.util.Arrays.stream(HighFiveSkillCatalog.binding(HighFiveProfessionBrain.Ability.TITAN_GUTS).skillIds())
            .anyMatch(id -> id == 139), "Guts is mapped to High Five skill 139");
        check(java.util.Arrays.stream(HighFiveSkillCatalog.binding(HighFiveProfessionBrain.Ability.FIST_FURY).skillIds())
            .anyMatch(id -> id == 222), "Fury Fists is mapped to High Five skill 222");
        check(HighFiveSkillCatalog.binding(HighFiveProfessionBrain.Ability.BASIC_ATTACK).kind
            == HighFiveSkillCatalog.BindingKind.NATIVE_COMMAND,
            "basic attack is correctly classified as a native command, not a cast skill");
        check(HighFiveSkillCatalog.binding(HighFiveProfessionBrain.Ability.KAMAEL_TRANSFORM).kind
            == HighFiveSkillCatalog.BindingKind.CLASS_SPECIFIC_REVIEW,
            "unverified Kamael transformation is not assigned a guessed skill ID");
        for (var entry : HighFiveSkillCatalog.all().entrySet())
        {
            var candidateSkillIds = entry.getValue().skillIds();
            check(java.util.Arrays.stream(candidateSkillIds).allMatch(id -> id > 0),
                "skill IDs are positive for " + entry.getKey());
            check(java.util.Arrays.stream(candidateSkillIds).distinct().count() == candidateSkillIds.length,
                "skill IDs are unique within binding " + entry.getKey());
        }

        System.out.println("PASS: " + profiles.size() + " profession profiles and all tactical smoke tests.");
    }
    private static void check(boolean ok, String label)
    {
        if (!ok) throw new AssertionError(label);
    }
}
