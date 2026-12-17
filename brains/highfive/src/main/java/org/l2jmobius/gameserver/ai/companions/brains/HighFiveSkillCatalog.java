package org.l2jmobius.gameserver.ai.companions.brains;

import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * High Five skill-ID candidates cross-checked against the repository's
 * skillname-e_id.txt export. A candidate is not permission to cast: the runtime
 * adapter must still verify that this exact companion knows the skill, that it
 * is usable/ready, and that its weapon, target, range and conditions match.
 */
public final class HighFiveSkillCatalog
{
    public enum BindingKind
    {
        SKILL_CANDIDATES,
        NATIVE_COMMAND,
        CLASS_SPECIFIC_REVIEW
    }

    public static final class Skill
    {
        public final int id;
        public final String name;

        private Skill(int id, String name)
        {
            if (id <= 0) throw new IllegalArgumentException("Skill ID must be positive");
            this.id = id;
            this.name = Objects.requireNonNull(name, "name");
        }
    }

    public static final class Binding
    {
        public final BindingKind kind;
        public final List<Skill> skills;
        public final String note;

        private Binding(BindingKind kind, List<Skill> skills, String note)
        {
            this.kind = Objects.requireNonNull(kind, "kind");
            this.skills = List.copyOf(skills);
            this.note = Objects.requireNonNull(note, "note");
            if (kind == BindingKind.SKILL_CANDIDATES && this.skills.isEmpty())
                throw new IllegalArgumentException("Skill candidate binding cannot be empty");
            if (kind != BindingKind.SKILL_CANDIDATES && !this.skills.isEmpty())
                throw new IllegalArgumentException("Non-skill binding cannot contain skill IDs");
        }

        public int[] skillIds()
        {
            return skills.stream().mapToInt(s -> s.id).toArray();
        }
    }

    private static final Map<HighFiveProfessionBrain.Ability, Binding> BINDINGS;

    static
    {
        EnumMap<HighFiveProfessionBrain.Ability, Binding> m =
            new EnumMap<>(HighFiveProfessionBrain.Ability.class);

        // Threat control and defensive skills.
        add(m, HighFiveProfessionBrain.Ability.HATE_SINGLE, "Single-target hate candidates; choose only a learned class-appropriate skill.",
            s(28, "Aggression"), s(979, "Aggression"), s(286, "Provoke"));
        add(m, HighFiveProfessionBrain.Ability.HATE_AREA, "Area-hate candidates; availability differs by class.",
            s(18, "Aura of Hate"), s(980, "Hate Aura"));
        add(m, HighFiveProfessionBrain.Ability.SHIELD_DEFENCE, "Defensive skills; the adapter must evaluate skill-specific activation conditions.",
            s(110, "Ultimate Defense"), s(322, "Shield Fortress"), s(528, "Shield of Faith"), s(318, "Aegis Stance"));
        add(m, HighFiveProfessionBrain.Ability.TANK_STANCE, "Stances are mutually exclusive and must be selected by profession/weapon.",
            s(288, "Guard Stance"), s(318, "Aegis Stance"), s(339, "Parry Stance"), s(340, "Riposte Stance"), s(322, "Shield Fortress"));
        add(m, HighFiveProfessionBrain.Ability.TANK_CONTROL, "Shield control skills.",
            s(92, "Shield Stun"), s(352, "Shield Bash"), s(353, "Shield Slam"));

        // Warrior, polearm and fist skills.
        add(m, HighFiveProfessionBrain.Ability.POLEARM_AOE, "Polearm/AoE candidates; only learned skills with valid weapon and multiple targets may be used.",
            s(36, "Whirlwind"), s(48, "Thunder Storm"), s(347, "Earthquake"), s(361, "Shock Blast"), s(6047, "Whirlwind"));
        add(m, HighFiveProfessionBrain.Ability.POLEARM_STUN, "Crowd-control candidates for a real nearby cluster.",
            s(452, "Shock Stomp"), s(48, "Thunder Storm"));
        add(m, HighFiveProfessionBrain.Ability.POLEARM_DEBUFF, "Physical pressure reduction/control candidates.",
            s(116, "Howl"), s(362, "Armor Crush"));
        add(m, HighFiveProfessionBrain.Ability.CHARGE_ATTACK, "Force/sonic attacks; do not use without the server-confirmed charge prerequisites.",
            s(5, "Double Sonic Slash"), s(6, "Sonic Blaster"), s(9, "Sonic Buster"), s(261, "Triple Sonic Slash"), s(345, "Sonic Rage"));
        add(m, HighFiveProfessionBrain.Ability.HEAVY_ATTACK, "Generic physical attack candidates; weapon and class checks are mandatory.",
            s(3, "Power Strike"), s(255, "Power Smash"), s(260, "Hammer Crush"), s(315, "Crush of Doom"), s(497, "Crush of Pain"));
        add(m, HighFiveProfessionBrain.Ability.FIST_TOTEM_DEFENCE, "Totem choices; choose one at a time and respect the learned class skill.",
            s(292, "Bison Spirit Totem"), s(109, "Ogre Spirit Totem"), s(76, "Bear Spirit Totem"));
        add(m, HighFiveProfessionBrain.Ability.FIST_TOTEM_DAMAGE, "Damage-oriented totem candidates; mutually exclusive.",
            s(282, "Puma Spirit Totem"), s(425, "Hawk Spirit Totem"), s(83, "Wolf Spirit Totem"));
        add(m, HighFiveProfessionBrain.Ability.FIST_FURY, "Grand Khavatari toggle.",
            s(222, "Fury Fists"));

        // Ranged and dagger abilities.
        add(m, HighFiveProfessionBrain.Ability.BOW_ATTACK, "Bow attack candidates; weapon compatibility and range must be checked.",
            s(56, "Power Shot"), s(19, "Double Shot"), s(343, "Lethal Shot"), s(772, "Arrow Rain"), s(987, "Multiple Shot"), s(924, "Seven Arrow"), s(990, "Death Shot"));
        add(m, HighFiveProfessionBrain.Ability.BOW_CONTROL, "Bow control candidates.",
            s(101, "Stun Shot"), s(354, "Hamstring Shot"));
        add(m, HighFiveProfessionBrain.Ability.CROSSBOW_ATTACK, "Crossbow/Kamael ranged candidates; require a crossbow and learned skill.",
            s(487, "Penetrating Shot"), s(507, "Twin Shot"), s(508, "Rising Shot"), s(509, "Bleeding Shot"), s(790, "Wild Shot"));
        add(m, HighFiveProfessionBrain.Ability.CROSSBOW_CONTROL, "Crossbow control candidates.",
            s(509, "Bleeding Shot"), s(487, "Penetrating Shot"));
        add(m, HighFiveProfessionBrain.Ability.DAGGER_BURST, "Dagger burst candidates; positional/behind requirements are checked separately.",
            s(16, "Mortal Blow"), s(30, "Backstab"), s(263, "Deadly Blow"), s(344, "Lethal Blow"), s(409, "Critical Blow"), s(410, "Mortal Strike"), s(580, "Death Blow"), s(986, "Deadly Strike"), s(928, "Dual Blow"));
        add(m, HighFiveProfessionBrain.Ability.DAGGER_POSITIONAL, "Backstab is only valid when the server confirms positional requirements.",
            s(30, "Backstab"));
        review(m, HighFiveProfessionBrain.Ability.DAGGER_ESCAPE, "No universal dagger escape skill is safely inferable from the name/ID export; map per class skill tree.");

        // Mage abilities.
        add(m, HighFiveProfessionBrain.Ability.MAGIC_NUKE, "Generic spell candidates; the adapter must choose from this companion's actual learned spell set.",
            s(1177, "Wind Strike"), s(1181, "Flame Strike"), s(49, "Divine Strike"));
        add(m, HighFiveProfessionBrain.Ability.MAGIC_CONTROL, "Control/debuff candidates; target susceptibility and effect state are required.",
            s(102, "Entangle"), s(1169, "Curse Fear"), s(1222, "Curse Chaos"), s(1263, "Curse Gloom"), s(627, "Soul Shock"));
        add(m, HighFiveProfessionBrain.Ability.MAGIC_DEBUFF, "Debuff candidates; do not repeat on an immune or already affected target.",
            s(115, "Power Break"), s(1164, "Curse Weakness"), s(1168, "Curse Poison"), s(1336, "Curse of Doom"), s(1337, "Curse of Abyss"));
        add(m, HighFiveProfessionBrain.Ability.ARCANE_POWER, "Mage toggle.",
            s(337, "Arcane Power"));
        add(m, HighFiveProfessionBrain.Ability.ARCANE_AGILITY, "Summoner/mage defensive toggle; class availability must be verified.",
            s(338, "Arcane Agility"));

        // Summoner skills and commands.
        add(m, HighFiveProfessionBrain.Ability.SUMMON_CREATE, "Alternative servitor summons; the correct summon depends on class and learned skill tree.",
            s(1331, "Summon Feline Queen"), s(1332, "Summon Seraphim the Unicorn"), s(1333, "Summon Nightshade"), s(1334, "Summon Cursed Man"), s(912, "Summon Imperial Phoenix"), s(1349, "Final Servitor"));
        add(m, HighFiveProfessionBrain.Ability.SUMMON_HEAL, "Servitor recovery skills.",
            s(1127, "Servitor Heal"), s(1300, "Servitor Cure"));
        add(m, HighFiveProfessionBrain.Ability.SUMMON_BUFF, "Servitor buff candidates.",
            s(1139, "Servitor Magic Shield"), s(1140, "Servitor Physical Shield"), s(1141, "Servitor Haste"), s(1299, "Servitor Empowerment"), s(1301, "Servitor Blessing"), s(1496, "Servitor Barrier"));
        nativeCommand(m, HighFiveProfessionBrain.Ability.SUMMON_ATTACK, "Servitor attack is an AI command/target assignment, not a player skill cast.");

        // Support and utility.
        add(m, HighFiveProfessionBrain.Ability.HEAL_SINGLE, "Single-target heal candidates; select the strongest learned spell that is appropriate for missing HP.",
            s(1011, "Heal"), s(1217, "Greater Heal"), s(1401, "Major Heal"), s(5835, "Major Heal"), s(45, "Divine Heal"));
        add(m, HighFiveProfessionBrain.Ability.HEAL_GROUP, "Party heal candidates.",
            s(1027, "Group Heal"), s(1219, "Greater Group Heal"), s(1402, "Major Group Heal"), s(1553, "Chain Heal"));
        add(m, HighFiveProfessionBrain.Ability.HEAL_MAJOR, "High-priority single-target heal candidates.",
            s(1218, "Greater Battle Heal"), s(1401, "Major Heal"), s(5835, "Major Heal"), s(1015, "Battle Heal"));
        add(m, HighFiveProfessionBrain.Ability.CLEANSE, "Cleanse/purify candidates; effect-removal compatibility must be checked.",
            s(1018, "Purify"), s(1409, "Cleanse"), s(1510, "Soul Cleanse"), s(1551, "Mass Purify"));
        add(m, HighFiveProfessionBrain.Ability.REVIVE, "Resurrection candidates; only use when target is dead and revival is permitted.",
            s(1016, "Resurrection"), s(1254, "Mass Resurrection"), s(701, "Divine Healer Resurrection"));
        add(m, HighFiveProfessionBrain.Ability.MP_SUPPORT, "Servitor MP recovery.",
            s(1126, "Servitor Recharge"));
        add(m, HighFiveProfessionBrain.Ability.BUFF_PHYSICAL, "Physical support buff candidates; actual class-specific buff set is selected by the adapter.",
            s(1040, "Shield"), s(1240, "Guidance"), s(1243, "Bless Shield"), s(312, "Vicious Stance"), s(424, "War Frenzy"));
        add(m, HighFiveProfessionBrain.Ability.BUFF_MAGICAL, "Magical support buff candidates.",
            s(1036, "Magic Barrier"), s(1035, "Mental Shield"), s(1059, "Empower"), s(1303, "Wild Magic"), s(337, "Arcane Power"));
        review(m, HighFiveProfessionBrain.Ability.BUFF_GROUP, "Generic party buff is a policy request, not one universal skill ID; choose from the learned buff set.");
        add(m, HighFiveProfessionBrain.Ability.SONG, "Song candidates; choose only the class's learned song set and avoid duplicate active songs.",
            s(264, "Song of Earth"), s(265, "Song of Life"), s(266, "Song of Water"), s(267, "Song of Warding"), s(268, "Song of Wind"), s(269, "Song of Hunter"), s(270, "Song of Invocation"), s(304, "Song of Vitality"), s(305, "Song of Vengeance"), s(306, "Song of Flame Guard"), s(308, "Song of Storm Guard"), s(349, "Song of Renewal"), s(363, "Song of Meditation"), s(364, "Song of Champion"), s(437, "Song of Silence"));
        add(m, HighFiveProfessionBrain.Ability.DANCE, "Dance candidates; choose only the class's learned dance set and avoid conflicting dances.",
            s(271, "Dance of the Warrior"), s(272, "Dance of Inspiration"), s(273, "Dance of the Mystic"), s(274, "Dance of Fire"), s(275, "Dance of Fury"), s(276, "Dance of Concentration"), s(277, "Dance of Light"), s(307, "Dance of Aqua Guard"), s(309, "Dance of Earth Guard"), s(310, "Dance of the Vampire"), s(311, "Dance of Protection"), s(365, "Dance of Siren"), s(366, "Dance of Shadows"), s(367, "Dance of Medusa"));
        review(m, HighFiveProfessionBrain.Ability.DEBUFF_GROUP, "No universal group-debuff skill; resolve from class-specific learned debuffs.");
        add(m, HighFiveProfessionBrain.Ability.SPOIL, "Dwarf spoil skill.",
            s(254, "Spoil"));
        add(m, HighFiveProfessionBrain.Ability.SWEEP, "Dwarf sweep skills.",
            s(42, "Sweeper"), s(444, "Sweeper Festival"));
        add(m, HighFiveProfessionBrain.Ability.GOLEM_CREATE, "Dwarf siege/utility golem summons; select the correct learned golem.",
            s(13, "Summon Siege Golem"), s(25, "Summon Mechanic Golem"), s(299, "Summon Wild Hog Cannon"), s(301, "Summon Big Boom"), s(448, "Summon Swoop Cannon"));

        // Kamael, emergency defense and profession-specific actions.
        add(m, HighFiveProfessionBrain.Ability.KAMAEL_ATTACK, "Kamael-compatible candidates; the adapter must filter by the actual Kamael class and learned skill list.",
            s(476, "Dark Strike"), s(495, "Blade Rush"), s(627, "Soul Shock"), s(1441, "Soul to Empower"));
        add(m, HighFiveProfessionBrain.Ability.KAMAEL_CONTROL, "Kamael control candidates; target/range/state checks are mandatory.",
            s(627, "Soul Shock"), s(358, "Bluff"), s(495, "Blade Rush"));
        add(m, HighFiveProfessionBrain.Ability.KAMAEL_BUFF, "Kamael soul/defensive support candidates.",
            s(1441, "Soul to Empower"), s(1514, "Soul Barrier"));
        add(m, HighFiveProfessionBrain.Ability.SELF_DEFENCE, "Emergency defensive candidates; skill-specific HP/weapon conditions must be checked.",
            s(110, "Ultimate Defense"), s(139, "Guts"), s(443, "Force Barrier"), s(442, "Sonic Barrier"), s(1514, "Soul Barrier"), s(528, "Shield of Faith"));
        nativeCommand(m, HighFiveProfessionBrain.Ability.BASIC_ATTACK, "Basic attack is a native attack command, not a skill ID.");
        add(m, HighFiveProfessionBrain.Ability.DUELIST_COMBO, "Duelist sonic/charge combo candidates; order and charges are supplied by the class policy.",
            s(5, "Double Sonic Slash"), s(6, "Sonic Blaster"), s(7, "Sonic Storm"), s(9, "Sonic Buster"), s(261, "Triple Sonic Slash"), s(345, "Sonic Rage"), s(919, "Maximum Focus Sonic"));
        add(m, HighFiveProfessionBrain.Ability.TITAN_FRENZY, "Titan conditional attack toggles; server-side skill conditions must remain authoritative.",
            s(176, "Frenzy"), s(420, "Zealot"), s(290, "Final Frenzy"));
        add(m, HighFiveProfessionBrain.Ability.TITAN_GUTS, "Titan emergency defensive toggle.",
            s(139, "Guts"));
        add(m, HighFiveProfessionBrain.Ability.DAGGER_FINISHER, "Dagger finisher candidates; exact learned skill and target HP threshold are checked by policy.",
            s(344, "Lethal Blow"), s(580, "Death Blow"), s(986, "Deadly Strike"));
        review(m, HighFiveProfessionBrain.Ability.MAGE_FINISHER, "No separate universal mage finisher ID; use the learned MAGIC_NUKE candidate list and target-state policy.");
        add(m, HighFiveProfessionBrain.Ability.BOW_FINISHER, "Ranged finisher candidates.",
            s(343, "Lethal Shot"), s(990, "Death Shot"), s(924, "Seven Arrow"));
        add(m, HighFiveProfessionBrain.Ability.SUMMONER_NUKE, "Summoner personal attack candidate; class tree and target range must be checked.",
            s(70, "Drain Health"), s(6679, "Summoner's Strike"));
        review(m, HighFiveProfessionBrain.Ability.KAMAEL_TRANSFORM, "No safe universal Kamael transformation mapping confirmed; do not substitute unrelated Divine transformation IDs.");

        BINDINGS = Collections.unmodifiableMap(m);
        if (BINDINGS.size() != HighFiveProfessionBrain.Ability.values().length)
            throw new ExceptionInInitializerError("Every profession ability must have an explicit skill binding classification.");
    }

    private HighFiveSkillCatalog() {}

    public static Binding binding(HighFiveProfessionBrain.Ability ability)
    {
        return BINDINGS.get(Objects.requireNonNull(ability, "ability"));
    }

    public static Map<HighFiveProfessionBrain.Ability, Binding> all()
    {
        return BINDINGS;
    }

    private static Skill s(int id, String name)
    {
        return new Skill(id, name);
    }

    private static void add(Map<HighFiveProfessionBrain.Ability, Binding> m,
        HighFiveProfessionBrain.Ability ability, String note, Skill... skills)
    {
        put(m, ability, new Binding(BindingKind.SKILL_CANDIDATES, List.of(skills), note));
    }

    private static void nativeCommand(Map<HighFiveProfessionBrain.Ability, Binding> m,
        HighFiveProfessionBrain.Ability ability, String note)
    {
        put(m, ability, new Binding(BindingKind.NATIVE_COMMAND, List.of(), note));
    }

    private static void review(Map<HighFiveProfessionBrain.Ability, Binding> m,
        HighFiveProfessionBrain.Ability ability, String note)
    {
        put(m, ability, new Binding(BindingKind.CLASS_SPECIFIC_REVIEW, List.of(), note));
    }

    private static void put(Map<HighFiveProfessionBrain.Ability, Binding> m,
        HighFiveProfessionBrain.Ability ability, Binding binding)
    {
        if (m.put(ability, binding) != null)
            throw new ExceptionInInitializerError("Duplicate skill binding for " + ability);
    }
}
