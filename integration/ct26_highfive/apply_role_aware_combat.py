#!/usr/bin/env python3
"""Apply the reviewed High Five role-aware companion changes to pinned L2Hub sources."""
from __future__ import annotations

import argparse
from pathlib import Path


def replace_once(source: str, old: str, new: str, label: str) -> str:
    count = source.count(old)
    if count != 1:
        raise SystemExit(f"{label}: expected one exact match, found {count}.")
    return source.replace(old, new, 1)


def replace_method(source: str, signature: str, replacement: str, label: str) -> str:
    start = source.find(signature)
    if start < 0 or source.find(signature, start + 1) >= 0:
        raise SystemExit(f"{label}: expected one method signature.")
    brace = source.find("{", start)
    if brace < 0:
        raise SystemExit(f"{label}: method body not found.")
    depth = 0
    end = -1
    for index in range(brace, len(source)):
        if source[index] == "{":
            depth += 1
        elif source[index] == "}":
            depth -= 1
            if depth == 0:
                end = index + 1
                break
    if end < 0:
        raise SystemExit(f"{label}: unbalanced method body.")
    return source[:start] + replacement + source[end:]


def patch_tactics(path: Path) -> None:
    source = path.read_text(encoding="utf-8")
    source = replace_once(
        source,
        "\tprivate static final int AURA_OF_HATE = 18;\n",
        "\tprivate static final int AURA_OF_HATE = 18;\n"
        "\t/** Provoke — массовая провокация Warlord/Dreadnought в High Five. */\n"
        "\tprivate static final int PROVOKE = 286;\n",
        "Provoke constant",
    )

    taunt = r"""
	private static boolean taunt(Player tank, long now)
	{
		if (!tank.isInParty())
		{
			return false;
		}
		Monster threat = null;
		Player protectedMember = null;
		int bestPriority = -1;
		double bestDistance = Double.MAX_VALUE;
		for (Player member : tank.getParty().getMembers())
		{
			if ((member == tank) || member.isDead() || (tank.calculateDistance2D(member) > GUARD_RANGE))
			{
				continue;
			}
			for (Monster monster : World.getVisibleObjectsInRange(member, Monster.class, THREAT_RANGE))
			{
				if (monster.isAlikeDead() || !monster.isInCombat() || (PhantomHunterOutfit.victimOf(monster) != member))
				{
					continue;
				}
				// Сначала спасаем магов и саппортов: у них меньше шансов пережить фокус мобов.
				final int priority = member.isMageClass() ? 2 : 1;
				final double distance = tank.calculateDistance2D(monster);
				if ((priority > bestPriority) || ((priority == bestPriority) && (distance < bestDistance)))
				{
					threat = monster;
					protectedMember = member;
					bestPriority = priority;
					bestDistance = distance;
				}
			}
		}
		if (threat == null)
		{
			return false;
		}

		final Skill nativeProvoke = usable(tank, PROVOKE);
		final int nativeProvokeRange = (nativeProvoke == null) ? 0 : Math.max(0, nativeProvoke.getAffectRange());
		final int partyThreats = partyThreatCount(tank, Math.max(AURA_RANGE, nativeProvokeRange));
		// The selector sees the live party-threat situation and resolves only skills in this class tree.
		if (partyThreats > 1)
		{
			final Skill area = HighFiveNativeSkillAdapter.selectHate(tank,
				org.l2jmobius.gameserver.ai.companions.brains.HighFiveProfessionBrain.Ability.HATE_AREA, tank);
			if (area != null)
			{
				final int range = Math.max(0, area.getAffectRange());
				if ((range > 0) && !PhantomCompanionManager.inReach(tank, threat, range))
				{
					return moveToThreat(tank, threat, range, now);
				}
				tank.setTarget(tank);
				if (!HighFiveNativeSkillAdapter.revalidateHate(tank,
					org.l2jmobius.gameserver.ai.companions.brains.HighFiveProfessionBrain.Ability.HATE_AREA, area, tank)
					|| !PhantomCompat.useMagic(tank, area, false, false))
				{
					return false;
				}
				note(tank, "uses selected area-hate skill " + area.getName() + " to protect " + protectedMember.getName(), now);
				return true;
			}
		}

		final Skill selectedSingle = HighFiveNativeSkillAdapter.selectHate(tank,
			org.l2jmobius.gameserver.ai.companions.brains.HighFiveProfessionBrain.Ability.HATE_SINGLE, threat);
		if (selectedSingle != null)
		{
			final int range = Math.max(0, selectedSingle.getCastRange());
			if ((range > 0) && !PhantomCompanionManager.inReach(tank, threat, range))
			{
				return moveToThreat(tank, threat, range, now);
			}
			tank.setTarget(threat);
			if (!HighFiveNativeSkillAdapter.revalidateHate(tank,
				org.l2jmobius.gameserver.ai.companions.brains.HighFiveProfessionBrain.Ability.HATE_SINGLE, selectedSingle, threat)
				|| !PhantomCompat.useMagic(tank, selectedSingle, false, false))
			{
				return false;
			}
			note(tank, "uses selected single-target hate skill " + selectedSingle.getName() + " on " + threat.getName(), now);
			return true;
		}

		// Conservative native fallback preserves the old behavior if no catalog candidate is eligible.
		final Skill provoke = nativeProvoke;
		final int provokeRange = nativeProvokeRange;
		if ((provoke != null) && (partyThreats > 1))
		{
			if ((provokeRange > 0) && !PhantomCompanionManager.inReach(tank, threat, provokeRange))
			{
				return moveToThreat(tank, threat, provokeRange, now);
			}
			tank.setTarget(tank);
			if (PhantomCompat.useMagic(tank, provoke, false, false))
			{
				note(tank, "uses native Provoke fallback against party threats", now);
				return true;
			}
		}
		final Skill aggression = usable(tank, AGGRESSION);
		if (aggression != null)
		{
			final int range = Math.max(0, aggression.getCastRange());
			if ((range > 0) && !PhantomCompanionManager.inReach(tank, threat, range))
			{
				return moveToThreat(tank, threat, range, now);
			}
			tank.setTarget(threat);
			if (PhantomCompat.useMagic(tank, aggression, false, false))
			{
				note(tank, "uses native Aggression fallback on " + threat.getName(), now);
				return true;
			}
		}
		final Skill aura = usable(tank, AURA_OF_HATE);
		if (aura != null)
		{
			final int range = Math.max(0, aura.getAffectRange());
			if ((range > 0) && !PhantomCompanionManager.inReach(tank, threat, range))
			{
				return moveToThreat(tank, threat, range, now);
			}
			tank.setTarget(tank);
			if (PhantomCompat.useMagic(tank, aura, false, false))
			{
				note(tank, "uses native Aura of Hate fallback", now);
				return true;
			}
		}
		return false;
	}"""
    helpers = r"""

	/** @return сколько видимых мобов сейчас атакуют участников этой пати в радиусе */
	private static int partyThreatCount(Player tank, int range)
	{
		int count = 0;
		for (Monster monster : World.getVisibleObjectsInRange(tank, Monster.class, range))
		{
			if (monster.isAlikeDead() || !monster.isInCombat())
			{
				continue;
			}
			final var victim = PhantomHunterOutfit.victimOf(monster);
			if ((victim instanceof Player) && tank.getParty().containsPlayer((Player) victim))
			{
				count++;
			}
		}
		return count;
	}

	/** Танку не нужно стоять на месте, если угроза пока вне дальности его умения. */
	private static boolean moveToThreat(Player tank, Monster threat, int range, long now)
	{
		if (!tank.isMoving() || (tank.getTarget() != threat))
		{
			tank.setTarget(threat);
			tank.setRunning();
			tank.getAI().setIntentionMoveTo(threat);
		}
		note(tank, "moves to intercept " + threat.getName(), now);
		return true;
	}"""
    source = replace_method(source, "private static boolean taunt(Player tank, long now)", taunt + helpers, "Dreadnought threat routine")

    guard_method = r"""
	static boolean guardCompanion(Player tank, PhantomTemplate template, long now)
	{
		final int classId = tank.getPlayerClass().getId();
		if ((template == null) || ((template.getRole() != PhantomTemplate.Role.TANK) && (classId != 89) && (classId != 113)))
		{
			return false;
		}
		// Emergency Warlord/Dreadnought self-sustain takes priority over threat rotation.
		final int hpPercent = (int) ((tank.getCurrentHp() * 100) / Math.max(1, tank.getMaxHp()));
		if (hpPercent <= 10)
		{
			final Skill revival = usable(tank, 181);
			if (revival != null)
			{
				tank.setTarget(tank);
				if (PhantomCompat.useMagic(tank, revival, false, false))
				{
					note(tank, "uses Revival at critical HP", now);
					return true;
				}
			}
		}
		final int cpPercent = (int) ((tank.getCurrentCp() * 100) / Math.max(1, tank.getMaxCp()));
		if (cpPercent <= 30)
		{
			final Skill braveheart = usable(tank, 440);
			if (braveheart != null)
			{
				tank.setTarget(tank);
				if (PhantomCompat.useMagic(tank, braveheart, false, false))
				{
					note(tank, "uses Braveheart to restore CP", now);
					return true;
				}
			}
		}
		if (taunt(tank, now))
		{
			return true;
		}
		// Shock Stomp — mass stun on a group already threatening the party.
		final Skill shockStomp = usable(tank, 452);
		if ((shockStomp != null) && tank.isInParty() && (partyThreatCount(tank, Math.max(0, shockStomp.getAffectRange())) >= 2))
		{
			tank.setTarget(tank);
			if (!PhantomCompat.useMagic(tank, shockStomp, false, false))
			{
				return false;
			}
			note(tank, "uses " + shockStomp.getName() + " to control the attackers around the party", now);
			return true;
		}
		// Howl lowers P. Atk. of multiple nearby party attackers.
		final Skill howl = usable(tank, 116);
		if ((howl != null) && tank.isInParty() && (partyThreatCount(tank, Math.max(0, howl.getAffectRange())) >= 2))
		{
			tank.setTarget(tank);
			if (!PhantomCompat.useMagic(tank, howl, false, false))
			{
				return false;
			}
			note(tank, "uses " + howl.getName() + " to weaken the nearby attackers", now);
			return true;
		}
		return false;
	}"""
    source = replace_method(source, "static boolean guardCompanion(Player tank, PhantomTemplate template, long now)", guard_method, "Dreadnought crowd control")

    source = replace_once(
        source,
        "private static final Map<Integer, Long> LAST_NOTE = new ConcurrentHashMap<>();",
        "private static final Map<Integer, Long> LAST_NOTE = new ConcurrentHashMap<>();\n"
        + "\tprivate static final long TANK_YIELD_WAIT = 8000;\n"
        + "\tprivate static final long TANK_YIELD_RETRY_GAP = 10000;\n"
        + "\tprivate static final Map<Integer, Long> TANK_YIELD_START = new ConcurrentHashMap<>();\n"
        + "\tprivate static final Map<Integer, Integer> TANK_YIELD_TARGET = new ConcurrentHashMap<>();\n"
        + "\tprivate static final Map<Integer, Long> TANK_YIELD_RETRY = new ConcurrentHashMap<>();",
        "Mage handoff timeout state",
    )
    yield_method = r"""
	static boolean yieldMageForTank(Player mage, long now)
	{
		if (mage.isDead() || mage.isCastingNow() || mage.isSitting() || !mage.isMageClass() || !mage.isInParty() || !PhantomManager.getInstance().isPhantom(mage))
		{
			return false;
		}
		final PhantomTemplate mageTemplate = PhantomData.getInstance().getTemplate(mage.getName());
		if ((mageTemplate == null) || mageTemplate.isHunter() || mageTemplate.isReaper() || PhantomSupport.isSupport(mageTemplate))
		{
			return false;
		}

		final int mageId = mage.getObjectId();
		boolean foundThreat = false;
		for (Monster monster : World.getVisibleObjectsInRange(mage, Monster.class, THREAT_RANGE))
		{
			if (monster.isAlikeDead() || !monster.isInCombat() || (PhantomHunterOutfit.victimOf(monster) != mage))
			{
				continue;
			}
			foundThreat = true;

			boolean tankReady = false;
			for (Player member : mage.getParty().getMembers())
			{
				if ((member == mage) || member.isDead() || (member.calculateDistance2D(mage) > GUARD_RANGE))
				{
					continue;
				}
				final int classId = member.getPlayerClass().getId();
				final PhantomTemplate memberTemplate = PhantomManager.getInstance().isPhantom(member) ? PhantomData.getInstance().getTemplate(member.getName()) : null;
				final boolean configuredTank = (memberTemplate != null) && (memberTemplate.getRole() == PhantomTemplate.Role.TANK);
				if (((classId != 89) && (classId != 113) && !configuredTank) || !PhantomCompanionManager.getInstance().canGuardParty(member))
				{
					continue;
				}
				final Skill aura = usable(member, AURA_OF_HATE);
				final Skill single = usable(member, AGGRESSION);
				final Skill provoke = usable(member, PROVOKE);
				if ((provoke != null) || ((aura != null) && (member.calculateDistance2D(monster) <= AURA_RANGE)) || (single != null))
				{
					tankReady = true;
					break;
				}
			}
			if (!tankReady)
			{
				TANK_YIELD_START.remove(mageId);
				TANK_YIELD_TARGET.remove(mageId);
				TANK_YIELD_RETRY.remove(mageId);
				return false;
			}

			final int monsterId = monster.getObjectId();
			final Integer previousTarget = TANK_YIELD_TARGET.get(mageId);
			if ((previousTarget == null) || (previousTarget.intValue() != monsterId))
			{
				TANK_YIELD_TARGET.put(mageId, monsterId);
				TANK_YIELD_START.put(mageId, now);
				TANK_YIELD_RETRY.remove(mageId);
			}
			else
			{
				if (TANK_YIELD_RETRY.getOrDefault(mageId, 0L) > now)
				{
					return false;
				}
				final Long started = TANK_YIELD_START.get(mageId);
				if (started == null)
				{
					TANK_YIELD_START.put(mageId, now);
					TANK_YIELD_RETRY.remove(mageId);
				}
				else if ((now - started.longValue()) >= TANK_YIELD_WAIT)
				{
					TANK_YIELD_RETRY.put(mageId, now + TANK_YIELD_RETRY_GAP);
					TANK_YIELD_START.remove(mageId);
					note(mage, "resumes fighting " + monster.getName() + " because the tank did not take aggro", now);
					return false;
				}
			}

			mage.abortAttack();
			mage.setTarget(null);
			mage.getAI().setIntentionActive();
			away(mage, monster, now);
			note(mage, "yields " + monster.getName() + " to the party tank", now);
			return true;
		}
		if (!foundThreat)
		{
			TANK_YIELD_START.remove(mageId);
			TANK_YIELD_TARGET.remove(mageId);
			TANK_YIELD_RETRY.remove(mageId);
		}
		return false;
	}"""
    source = replace_method(source, "static boolean yieldMageForTank(Player mage, long now)", yield_method, "Mage threat handoff with timeout")

    buff_method = r"""
	static void configureCompanionClassBuffs(Player player, PhantomTemplate template)
	{
		if ((player == null) || (template == null) || template.isHunter() || template.isReaper() || PhantomSupport.isSupport(template))
		{
			return;
		}

		final int classId = player.getPlayerClass().getId();
		switch (classId)
		{
			case 88: // Duelist.
				addCompanionAutoBuff(player, 78); // War Cry.
				addCompanionAutoBuff(player, 297); // Duelist Spirit.
				addCompanionAutoBuff(player, 360); // Eye of Slayer.
				break;
			case 89: // Dreadnought.
				addCompanionAutoBuff(player, 78); // War Cry, if learned.
				addCompanionAutoBuff(player, 121); // Battle Roar: max HP increase and emergency self-heal.
				addCompanionAutoBuff(player, 360); // Eye of Slayer.
				addCompanionAutoBuff(player, 421); // Fell Swoop extends polearm AoE target count.
				break;
			case 113: // Titan.
				addCompanionAutoBuff(player, 78); // War Cry, if present in this H5 skill tree.
				addCompanionAutoBuff(player, 121); // Battle Roar: max HP increase and emergency self-heal.
				addCompanionAutoBuff(player, 536); // Over the Body; native CP condition.
				addCompanionAutoBuff(player, 139); // Guts; native HP condition.
				addCompanionAutoBuff(player, 176); // Frenzy; native HP condition.
				addCompanionAutoBuff(player, 420); // Zealot; native HP condition.
				break;
			case 114: // Grand Khavatari.
				configureGrandKhavatariTotem(player);
				break;
			default:
				break;
		}
		// Family-based handling covers any mage DD class, not only the four current templates.
		if (player.isMageClass())
		{
			addCompanionAutoBuff(player, 1532); // Enlightenment, if learned.
			if (classId == 95)
			{
				addCompanionAutoBuff(player, 434); // Necromancy.
			}
		}
		configureCompanionClassToggles(player, classId, System.currentTimeMillis());
	}"""
    source = replace_method(source, "static void configureCompanionClassBuffs(Player player, PhantomTemplate template)", buff_method, "Class-specific companion buffs")

    toggle_methods = r"""
	/** Activates class toggles only while fighting and turns HP/MP-draining toggles off before they become dangerous. */
	private static void configureCompanionClassToggles(Player player, int classId, long now)
	{
		if (player.isDead() || player.isCastingNow() || player.isSitting())
		{
			return;
		}
		final boolean inCombat = player.isInCombat() || (player.getTarget() instanceof Monster);
		final var weapon = player.getActiveWeaponItem();
		final String weaponType = (weapon == null) ? "" : weapon.getItemType().name();
		final boolean polearm = weaponType.contains("POLE");
		final boolean fists = weaponType.contains("FIST");
		final int mp = (int) ((player.getCurrentMp() * 100) / Math.max(1, player.getMaxMp()));
		final int hp = (int) ((player.getCurrentHp() * 100) / Math.max(1, player.getMaxHp()));

		switch (classId)
		{
			case 88: // Duelist.
				if (maintainToggle(player, 312, inCombat, mp, 60, 25, "Vicious Stance", now)) return;
				if (maintainToggle(player, 335, inCombat, mp, 70, 25, "Fortitude", now)) return;
				break;
			case 89: // Dreadnought.
				if (maintainToggle(player, 312, inCombat, mp, 60, 25, "Vicious Stance", now)) return;
				if (maintainToggle(player, 422, inCombat && polearm, mp, 60, 25, "Polearm Accuracy", now)) return;
				if (maintainToggle(player, 424, inCombat, mp, 70, 25, "War Frenzy", now)) return;
				if (maintainToggle(player, 335, inCombat, mp, 70, 25, "Fortitude", now)) return;
				break;
			case 113: // Titan.
				if (maintainToggle(player, 312, inCombat, mp, 60, 25, "Vicious Stance", now)) return;
				if (maintainToggle(player, 335, inCombat, mp, 70, 25, "Fortitude", now)) return;
				break;
			case 114: // Grand Khavatari.
				if (maintainToggle(player, 222, inCombat && fists, hp, 80, 55, "Fist Fury", now)) return;
				if (maintainToggle(player, 335, inCombat, mp, 70, 25, "Fortitude", now)) return;
				break;
			default:
				break;
		}
		if (player.isMageClass())
		{
			if (maintainToggle(player, 337, inCombat, hp, 85, 65, "Arcane Power", now)) return;
			if (maintainToggle(player, 338, inCombat, hp, 85, 65, "Arcane Agility", now)) return;
		}
	}

	/** @return true when a toggle was actually switched this tick. */
	private static boolean maintainToggle(Player player, int skillId, boolean inCombat, int currentPercent, int activateAt, int deactivateAt, String label, long now)
	{
		final Skill skill = player.getKnownSkill(skillId);
		if ((skill == null) || !skill.isToggle())
		{
			return false;
		}
		final boolean active = player.isAffectedBySkill(skillId);
		final boolean shouldBeOn = inCombat && (active ? (currentPercent > deactivateAt) : (currentPercent >= activateAt));
		if (active == shouldBeOn)
		{
			return false;
		}
		if (shouldBeOn && player.isSkillDisabled(skill))
		{
			return false;
		}
		final var previousTarget = player.getTarget();
		player.setTarget(player);
		final boolean used = PhantomCompat.useMagic(player, skill, false, false);
		player.setTarget(previousTarget);
		if (!used)
		{
			return false;
		}
		note(player, (shouldBeOn ? "activates " : "deactivates ") + label, now);
		return true;
	}"""
    source = replace_once(
        source,
        "\tprivate static void addFirstCompanionAutoBuff(Player player, int... skillIds)",
        toggle_methods + "\n\tprivate static void addFirstCompanionAutoBuff(Player player, int... skillIds)",
        "Class toggle controller",
    )

    totem_method = r"""
	private static void configureGrandKhavatariTotem(Player player)
	{
		final int hp = (int) ((player.getCurrentHp() * 100) / Math.max(1, player.getMaxHp()));
		final int[] totems = { 292, 425, 282, 109, 76, 298 }; // Bison, Hawk, Puma, Ogre, Bear, Rabbit.
		int selected = 0;
		if ((hp < 60) && (player.getKnownSkill(292) != null))
		{
			selected = 292;
		}
		else
		{
			for (int skillId : new int[] { 425, 282, 109, 76, 298 })
			{
				if (player.getKnownSkill(skillId) != null)
				{
					selected = skillId;
					break;
				}
			}
		}
		final var autoBuffs = player.getAutoUseSettings().getAutoBuffs();
		for (int skillId : totems)
		{
			if (skillId != selected)
			{
				autoBuffs.remove(Integer.valueOf(skillId));
			}
		}
		if (selected > 0)
		{
			addCompanionAutoBuff(player, selected);
		}
	}"""
    source = replace_method(source, "private static void addFirstCompanionAutoBuff(Player player, int... skillIds)", totem_method, "Grand Khavatari totem selection")

    path.write_text(source, encoding="utf-8")


def patch_combos(path: Path) -> None:
    source = path.read_text(encoding="utf-8")
    order_method = r"""
	static List<Skill> order(Player player, List<Skill> attacks)
	{
		final PhantomTemplate template = PhantomManager.getInstance().isPhantom(player) ? PhantomData.getInstance().getTemplate(player.getName()) : null;
		final boolean personalCompanion = (template != null) && !template.isHunter() && !template.isReaper() && !PhantomSupport.isSupport(template);
		return (PhantomHuntersConfig.HUNTER_CLASS_COMBOS || personalCompanion) ? order(player, attacks, mastery(player)) : attacks;
	}"""
    source = replace_method(source, "static List<Skill> order(Player player, List<Skill> attacks)", order_method, "Personal class-combo activation")
    path.write_text(source, encoding="utf-8")


def patch_manager(path: Path) -> None:
    source = path.read_text(encoding="utf-8")
    old = """\tpublic boolean isCompanion(PhantomTemplate template)
\t{
\t\treturn _companions.containsKey(key(template.getName()));
\t}"""
    new = old + """

\t/**
\t * Whether this member is currently allowed to intercept party threats.
\t * Real players can always respond; personal companions in STAY/LEAD and autonomous hunters cannot.
\t */
\tboolean canGuardParty(Player member)
\t{
\t\tif (!PhantomManager.getInstance().isPhantom(member))
\t\t{
\t\t\treturn true;
\t\t}
\t\tfinal Companion companion = _companions.get(key(member.getName()));
\t\treturn (companion != null) && !companion.hunter
\t\t\t&& ((companion.mode == Mode.ASSIST) || (companion.mode == Mode.FOLLOW) || (companion.mode == Mode.HUNT));
\t}"""
    source = replace_once(source, old, new, "Party tank mode gate")
    path.write_text(source, encoding="utf-8")


def patch_outfit(path: Path) -> None:
    source = path.read_text(encoding="utf-8")
    setup_companion = r"""
	static void setupCompanionCombat(Player player)
	{
		// Личные бойцы всегда подготавливают заряды, даже если HunterCombatFixes выключен.
		setupCombat(player, true);
	}"""
    source = replace_method(source, "static void setupCompanionCombat(Player player)", setup_companion, "Personal companion combat setup")

    source = replace_once(
        source,
        "\tprivate static void setupCombat(Player player)\n\t{",
        "\tprivate static void setupCombat(Player player)\n\t{\n\t\tsetupCombat(player, false);\n\t}\n\n\tprivate static void setupCombat(Player player, boolean personalCompanion)\n\t{",
        "Separate hunter and personal combat setup",
    )
    source = replace_once(
        source,
        "final List<Skill> attacks = PhantomClassCombos.order(player, attackList(player, focus));",
        "List<Skill> attacks = PhantomClassCombos.order(player, attackList(player, focus));\n"
        + "\t\tif (personalCompanion && (player.getPlayerClass().getId() == 89))\n"
        + "\t\t{\n"
        + "\t\t\tattacks = prioritizeDreadnoughtAttacks(attacks);\n"
        + "\t\t}\n"
        + "\t\telse if (personalCompanion && (player.getPlayerClass().getId() == 113))\n"
        + "\t\t{\n"
        + "\t\t\tattacks = prioritizeTitanAttacks(player, attacks);\n"
        + "\t\t}",
        "Dreadnought AoE attack priority",
    )
    priority_method = r"""
	private static List<Skill> prioritizeDreadnoughtAttacks(List<Skill> attacks)
	{
		// High-level polearm AoE first, then the older area skills and class-combo fallback.
		final int[] priority = { 361, 347, 995, 48, 36, 921, 920 }; // Whirlwind, Thunder Storm, Shock Blast, Earthquake, Rush Impact, combo attacks.
		final List<Skill> ordered = new ArrayList<>();
		for (int skillId : priority)
		{
			for (Skill skill : attacks)
			{
				if ((skill.getId() == skillId) && !ordered.contains(skill))
				{
					ordered.add(skill);
					break;
				}
			}
		}
		for (Skill skill : attacks)
		{
			if (!ordered.contains(skill))
			{
				ordered.add(skill);
			}
		}
		return ordered;
	}"""
    titan_priority_method = r"""
	private static List<Skill> prioritizeTitanAttacks(Player player, List<Skill> attacks)
	{
		// Titan can use both two-handed weapons and a polearm; choose the rotation from its equipped weapon.
		final var weapon = player.getActiveWeaponItem();
		final boolean polearm = (weapon != null) && weapon.getItemType().name().contains("POLE");
		final int[] priority = polearm ? new int[] { 347, 361, 48, 36, 995, 362, 777, 315 } : new int[] { 777, 995, 362, 315, 347, 361, 48, 36 };
		final List<Skill> ordered = new ArrayList<>();
		for (int skillId : priority)
		{
			for (Skill skill : attacks)
			{
				if ((skill.getId() == skillId) && !ordered.contains(skill))
				{
					ordered.add(skill);
					break;
				}
			}
		}
		for (Skill skill : attacks)
		{
			if (!ordered.contains(skill))
			{
				ordered.add(skill);
			}
		}
		return ordered;
	}"""
    source = replace_once(
        source,
        "\tprivate static Skill focusSkill(Player player)",
        priority_method + "\n" + titan_priority_method + "\n\tprivate static Skill focusSkill(Player player)",
        "Titan attack priority",
    )

    source = source.replace(
        "final Skill focus = PhantomHuntersConfig.HUNTER_COMBAT_FIXES ? focusSkill(player) : null;",
        "final Skill focus = (PhantomHuntersConfig.HUNTER_COMBAT_FIXES || personalCompanion) ? focusSkill(player) : null;",
        1,
    )
    source = replace_once(
        source,
        "for (Skill skill : autoAttacks(attacks, (caster || (focus != null)) ? 3 : 2))",
        "for (Skill skill : autoAttacks(attacks, (personalCompanion || caster || (focus != null)) ? 3 : 2))",
        "Three-skill personal DD rotation",
    )
    path.write_text(source, encoding="utf-8")


def replace_in_method(source: str, signature: str, old: str, new: str, label: str) -> str:
    start = source.find(signature)
    if start < 0 or source.find(signature, start + 1) >= 0:
        raise SystemExit(f"{label}: expected one method signature.")
    brace = source.find("{", start)
    depth = 0
    end = -1
    for index in range(brace, len(source)):
        if source[index] == "{":
            depth += 1
        elif source[index] == "}":
            depth -= 1
            if depth == 0:
                end = index + 1
                break
    if end < 0:
        raise SystemExit(f"{label}: unbalanced method body.")
    method = source[start:end]
    method = replace_once(method, old, new, label)
    return source[:start] + method + source[end:]


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--source-root", type=Path, required=True)
    args = parser.parse_args()
    tactics = args.source_root / "PhantomTactics.java"
    manager = args.source_root / "PhantomCompanionManager.java"
    combos = args.source_root / "PhantomClassCombos.java"
    outfit = args.source_root / "PhantomHunterOutfit.java"
    patch_tactics(tactics)
    patch_manager(manager)
    patch_combos(combos)
    patch_outfit(outfit)
    print("Applied role-aware Dreadnought, mage, warrior and class-buff changes.")


if __name__ == "__main__":
    main()
