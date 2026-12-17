package org.l2jmobius.gameserver.ai.companions.brains;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Rules-only High Five profession brain.
 *
 * This module deliberately has no L2Hub/game-server dependencies. A future
 * adapter translates live character state into Context and translates Intents
 * back into native L2Hub actions. It never casts a skill by numeric ID.
 */
public final class HighFiveProfessionBrain
{
    public enum Role { TANK, FRONTLINE, DAMAGE, HEALER, BUFFER, SUMMONER, SPOILER }
    public enum Style { SHIELD_TANK, POLEARM, HEAVY_MELEE, FIST, BOW, CROSSBOW, DAGGER, MAGE, SUMMONER, HEALER, BUFFER, SONG, DANCE, DWARF, KAMAEL_MELEE, KAMAEL_HYBRID, KAMAEL_RANGED, KAMAEL_SUPPORT }
    public enum Mode { ASSIST, FOLLOW, HUNT, STAY, LEAD }
    public enum Weapon { NONE, SWORD, DUAL_SWORD, BLUNT, TWO_HAND, POLEARM, FIST, DAGGER, BOW, CROSSBOW, OTHER }
    public enum Ability
    {
        HATE_SINGLE, HATE_AREA, SHIELD_DEFENCE, TANK_STANCE, TANK_CONTROL,
        POLEARM_AOE, POLEARM_STUN, POLEARM_DEBUFF, CHARGE_ATTACK, HEAVY_ATTACK,
        FIST_TOTEM_DEFENCE, FIST_TOTEM_DAMAGE, FIST_FURY,
        BOW_ATTACK, BOW_CONTROL, CROSSBOW_ATTACK, CROSSBOW_CONTROL,
        DAGGER_BURST, DAGGER_POSITIONAL, DAGGER_ESCAPE,
        MAGIC_NUKE, MAGIC_CONTROL, MAGIC_DEBUFF, ARCANE_POWER, ARCANE_AGILITY,
        SUMMON_CREATE, SUMMON_HEAL, SUMMON_BUFF, SUMMON_ATTACK,
        HEAL_SINGLE, HEAL_GROUP, HEAL_MAJOR, CLEANSE, REVIVE, MP_SUPPORT,
        BUFF_PHYSICAL, BUFF_MAGICAL, BUFF_GROUP, SONG, DANCE, DEBUFF_GROUP,
        SPOIL, SWEEP, GOLEM_CREATE, KAMAEL_ATTACK, KAMAEL_CONTROL, KAMAEL_BUFF,
        SELF_DEFENCE, BASIC_ATTACK, DUELIST_COMBO, TITAN_FRENZY, TITAN_GUTS,
        DAGGER_FINISHER, MAGE_FINISHER, BOW_FINISHER, SUMMONER_NUKE, KAMAEL_TRANSFORM
    }
    public enum Action
    {
        REVIVE_ALLY, EMERGENCY_HEAL, HEAL_ALLY, GROUP_HEAL, CLEANSE_ALLY,
        INTERCEPT_THREAT, TAUNT_THREAT, AREA_TAUNT, DEFEND, CONTROL_THREATS,
        KITE_FROM_THREAT, HANDOFF_THREAT_TO_TANK, MAINTAIN_RANGE,
        SUMMON_COMPANION, SUPPORT_SUMMON, COMMAND_SUMMON,
        APPLY_BUFFS, MAINTAIN_SONGS, MAINTAIN_DANCES, APPLY_DEBUFF,
        SPOIL_TARGET, SWEEP_CORPSE, USE_CLASS_SKILL, APPROACH_TARGET,
        ATTACK_FOCUS, FOLLOW_OWNER, HOLD_POSITION, WAIT
    }
    public static final class Profile
    {
        public final int classId;
        public final String name;
        public final Role role;
        public final Style style;
        private Profile(int id, String name, Role role, Style style)
        {
            this.classId = id; this.name = name; this.role = role; this.style = style;
        }
    }
    public static final class Intent
    {
        public final Action action;
        public final Ability ability;
        public final String reason;
        private Intent(Action action, Ability ability, String reason)
        {
            this.action = action; this.ability = ability; this.reason = reason;
        }
        @Override public String toString() { return action + (ability == null ? "" : "(" + ability + ")") + ": " + reason; }
    }
    public static final class Context
    {
        public final Mode mode;
        public final Weapon weapon;
        public final int hp, mp, cp, targetHpPercent, nearbyEnemies;
        public final boolean inCombat, focusExists, focusInRange, targetIsSpoiled, spoiledCorpseExists;
        public final boolean selfThreatened, partyThreatened, multiplePartyThreats, healerThreatened;
        public final boolean tankReady, tankHasIntercepted, allyCritical, groupNeedsHealing, deadAlly;
        public final boolean cleanseNeeded, buffsDue, songsDue, dancesDue, summonAlive, summonThreatened;
        public final boolean targetClose, targetAtRangedDistance, targetBehindAvailable, targetDebuffUseful;
        public final boolean allowSupportDamage;
        public final Set<Ability> known, ready;

        private Context(Builder b)
        {
            mode=b.mode; weapon=b.weapon; hp=b.hp; mp=b.mp; cp=b.cp; targetHpPercent=b.targetHpPercent; nearbyEnemies=b.nearbyEnemies; inCombat=b.inCombat;
            focusExists=b.focusExists; focusInRange=b.focusInRange; targetIsSpoiled=b.targetIsSpoiled;
            spoiledCorpseExists=b.spoiledCorpseExists; selfThreatened=b.selfThreatened;
            partyThreatened=b.partyThreatened; multiplePartyThreats=b.multiplePartyThreats;
            healerThreatened=b.healerThreatened; tankReady=b.tankReady; tankHasIntercepted=b.tankHasIntercepted;
            allyCritical=b.allyCritical; groupNeedsHealing=b.groupNeedsHealing; deadAlly=b.deadAlly;
            cleanseNeeded=b.cleanseNeeded; buffsDue=b.buffsDue; songsDue=b.songsDue; dancesDue=b.dancesDue;
            summonAlive=b.summonAlive; summonThreatened=b.summonThreatened; targetClose=b.targetClose;
            targetAtRangedDistance=b.targetAtRangedDistance; targetBehindAvailable=b.targetBehindAvailable;
            targetDebuffUseful=b.targetDebuffUseful; allowSupportDamage=b.allowSupportDamage;
            known=Collections.unmodifiableSet(EnumSet.copyOf(b.known));
            ready=Collections.unmodifiableSet(EnumSet.copyOf(b.ready));
        }
        public static Builder builder() { return new Builder(); }
        public static final class Builder
        {
            private Mode mode=Mode.ASSIST; private Weapon weapon=Weapon.NONE;
            private int hp=100,mp=100,cp=100,targetHpPercent=100,nearbyEnemies=1;
            private boolean inCombat,focusExists,focusInRange,targetIsSpoiled,spoiledCorpseExists;
            private boolean selfThreatened,partyThreatened,multiplePartyThreats,healerThreatened;
            private boolean tankReady,tankHasIntercepted,allyCritical,groupNeedsHealing,deadAlly;
            private boolean cleanseNeeded,buffsDue,songsDue,dancesDue,summonAlive,summonThreatened;
            private boolean targetClose,targetAtRangedDistance,targetBehindAvailable,targetDebuffUseful,allowSupportDamage;
            private final EnumSet<Ability> known=EnumSet.noneOf(Ability.class), ready=EnumSet.noneOf(Ability.class);
            public Builder mode(Mode v){mode=v;return this;} public Builder weapon(Weapon v){weapon=v;return this;}
            public Builder hp(int v){hp=clamp(v);return this;} public Builder mp(int v){mp=clamp(v);return this;} public Builder cp(int v){cp=clamp(v);return this;}
            public Builder targetHp(int v){targetHpPercent=clamp(v);return this;} public Builder nearbyEnemies(int v){nearbyEnemies=Math.max(0,v);return this;}
            public Builder inCombat(boolean v){inCombat=v;return this;} public Builder focus(boolean exists,boolean inRange){focusExists=exists;focusInRange=inRange;return this;}
            public Builder spoil(boolean targetSpoiled,boolean corpse){targetIsSpoiled=targetSpoiled;spoiledCorpseExists=corpse;return this;}
            public Builder threats(boolean self,boolean party,boolean multiple,boolean healer){selfThreatened=self;partyThreatened=party;multiplePartyThreats=multiple;healerThreatened=healer;return this;}
            public Builder tank(boolean ready,boolean intercepted){tankReady=ready;tankHasIntercepted=intercepted;return this;}
            public Builder healing(boolean critical,boolean group,boolean dead){allyCritical=critical;groupNeedsHealing=group;deadAlly=dead;return this;}
            public Builder cleanseNeeded(boolean v){cleanseNeeded=v;return this;} public Builder buffsDue(boolean v){buffsDue=v;return this;}
            public Builder songsDue(boolean v){songsDue=v;return this;} public Builder dancesDue(boolean v){dancesDue=v;return this;}
            public Builder summon(boolean alive,boolean threatened){summonAlive=alive;summonThreatened=threatened;return this;}
            public Builder targetGeometry(boolean close,boolean ranged,boolean behind){targetClose=close;targetAtRangedDistance=ranged;targetBehindAvailable=behind;return this;}
            public Builder targetDebuffUseful(boolean v){targetDebuffUseful=v;return this;} public Builder allowSupportDamage(boolean v){allowSupportDamage=v;return this;}
            public Builder liveSkills(int classId, HighFiveSkillResolver.SkillState state){HighFiveSkillResolver.populateContext(classId,state,this);return this;}
            public Builder knows(Ability... a){Collections.addAll(known,a);return this;}
            public Builder ready(Ability... a){Collections.addAll(ready,a);known.addAll(List.of(a));return this;}
            public Context build(){return new Context(this);}
            private static int clamp(int v){return Math.max(0,Math.min(100,v));}
        }
    }

    private static final Profile[] PROFILES = {
        p(88,"Duelist",Role.DAMAGE,Style.HEAVY_MELEE), p(89,"Dreadnought",Role.FRONTLINE,Style.POLEARM),
        p(90,"Phoenix Knight",Role.TANK,Style.SHIELD_TANK), p(91,"Hell Knight",Role.TANK,Style.SHIELD_TANK),
        p(92,"Sagittarius",Role.DAMAGE,Style.BOW), p(93,"Adventurer",Role.DAMAGE,Style.DAGGER),
        p(94,"Archmage",Role.DAMAGE,Style.MAGE), p(95,"Soultaker",Role.DAMAGE,Style.MAGE),
        p(96,"Arcana Lord",Role.SUMMONER,Style.SUMMONER), p(97,"Cardinal",Role.HEALER,Style.HEALER),
        p(98,"Hierophant",Role.BUFFER,Style.BUFFER), p(99,"Eva's Templar",Role.TANK,Style.SHIELD_TANK),
        p(100,"Sword Muse",Role.BUFFER,Style.SONG), p(101,"Wind Rider",Role.DAMAGE,Style.DAGGER),
        p(102,"Moonlight Sentinel",Role.DAMAGE,Style.BOW), p(103,"Mystic Muse",Role.DAMAGE,Style.MAGE),
        p(104,"Elemental Master",Role.SUMMONER,Style.SUMMONER), p(105,"Eva's Saint",Role.HEALER,Style.HEALER),
        p(106,"Shillien Templar",Role.TANK,Style.SHIELD_TANK), p(107,"Spectral Dancer",Role.BUFFER,Style.DANCE),
        p(108,"Ghost Hunter",Role.DAMAGE,Style.DAGGER), p(109,"Ghost Sentinel",Role.DAMAGE,Style.BOW),
        p(110,"Storm Screamer",Role.DAMAGE,Style.MAGE), p(111,"Spectral Master",Role.SUMMONER,Style.SUMMONER),
        p(112,"Shillien Saint",Role.HEALER,Style.HEALER), p(113,"Titan",Role.DAMAGE,Style.HEAVY_MELEE),
        p(114,"Grand Khavatari",Role.DAMAGE,Style.FIST), p(115,"Dominator",Role.BUFFER,Style.BUFFER),
        p(116,"Doomcryer",Role.BUFFER,Style.BUFFER), p(117,"Maestro",Role.DAMAGE,Style.DWARF),
        p(118,"Fortune Seeker",Role.SPOILER,Style.DWARF), p(131,"Doombringer",Role.DAMAGE,Style.KAMAEL_MELEE),
        p(132,"Soul Hound (male)",Role.DAMAGE,Style.KAMAEL_HYBRID), p(133,"Soul Hound (female)",Role.DAMAGE,Style.KAMAEL_HYBRID),
        p(134,"Trickster",Role.DAMAGE,Style.KAMAEL_RANGED), p(136,"Judicator",Role.BUFFER,Style.KAMAEL_SUPPORT)
    };

    private HighFiveProfessionBrain() {}
    private static Profile p(int id,String name,Role role,Style style){return new Profile(id,name,role,style);}
    public static List<Profile> profiles(){return List.of(PROFILES.clone());}
    public static Profile profile(int classId){for(Profile p:PROFILES)if(p.classId==classId)return p;return null;}
    public static List<Intent> decide(int classId, Context c)
    {
        Objects.requireNonNull(c,"context");
        Profile p=profile(classId);
        if(p==null)return List.of(new Intent(Action.WAIT,null,"Unknown class: leave control to native L2Hub AI."));
        List<Intent> out=new ArrayList<>();
        if(c.mode==Mode.STAY)return List.of(new Intent(Action.HOLD_POSITION,null,"STAY mode is authoritative."));
        if(c.mode==Mode.LEAD && !c.inCombat)return List.of(new Intent(Action.FOLLOW_OWNER,null,"LEAD mode keeps formation outside combat."));
        switch(p.role)
        {
            case HEALER -> healer(c,out);
            case BUFFER -> buffer(p,c,out);
            case FRONTLINE -> frontline(p,c,out);
            case SUMMONER -> summoner(c,out);
            case TANK -> tank(p,c,out);
            case SPOILER -> spoiler(c,out);
            case DAMAGE -> damage(p,c,out);
        }
        if(out.isEmpty())out.add(new Intent(c.focusExists?Action.ATTACK_FOCUS:Action.FOLLOW_OWNER,null,"No higher-priority class action is currently valid."));
        return List.copyOf(out);
    }
    private static void add(List<Intent> o,Context c,Action a,Ability s,String why)
    { if(s==null || (c.known.contains(s)&&c.ready.contains(s)))o.add(new Intent(a,s,why)); }
    private static void healer(Context c,List<Intent> o)
    {
        add(o,c,Action.REVIVE_ALLY,Ability.REVIVE,"Resurrect a fallen party member when safe.");
        if(c.allyCritical)add(o,c,Action.EMERGENCY_HEAL,Ability.HEAL_MAJOR,"Save the ally at immediate risk.");
        if(c.cleanseNeeded)add(o,c,Action.CLEANSE_ALLY,Ability.CLEANSE,"Remove a dangerous removable effect.");
        if(c.groupNeedsHealing)add(o,c,Action.GROUP_HEAL,Ability.HEAL_GROUP,"Heal multiple injured allies efficiently.");
        add(o,c,Action.HEAL_ALLY,Ability.HEAL_SINGLE,"Restore injured party members without overhealing.");
        if(!o.isEmpty())return;
        if(c.selfThreatened&&c.tankReady&&!c.tankHasIntercepted)add(o,c,Action.HANDOFF_THREAT_TO_TANK,null,"Request a ready tank to intercept before spending healer resources.");
        if(c.selfThreatened)add(o,c,Action.KITE_FROM_THREAT,Ability.SELF_DEFENCE,"Create distance while remaining within party support range.");
        if(c.allowSupportDamage)add(o,c,Action.ATTACK_FOCUS,Ability.BASIC_ATTACK,"Only attack when no support task is pending.");
        else o.add(new Intent(Action.FOLLOW_OWNER,null,"Stay in healing range and preserve MP."));
    }
    private static void buffer(Profile p,Context c,List<Intent> o)
    {
        if(c.allyCritical)add(o,c,Action.EMERGENCY_HEAL,Ability.HEAL_MAJOR,"Emergency support when a party member is about to die.");
        if(c.cleanseNeeded)add(o,c,Action.CLEANSE_ALLY,Ability.CLEANSE,"Remove a dangerous removable effect.");
        if(!o.isEmpty())return;
        if(p.style==Style.SONG&&c.songsDue)add(o,c,Action.MAINTAIN_SONGS,Ability.SONG,"Refresh the required song set without duplicating active songs.");
        if(p.style==Style.DANCE&&c.dancesDue)add(o,c,Action.MAINTAIN_DANCES,Ability.DANCE,"Refresh the required dance set without conflicting dances.");
        if(c.buffsDue)add(o,c,Action.APPLY_BUFFS,Ability.BUFF_GROUP,"Choose buffs from actual party composition and avoid replacing stronger effects.");
        if(c.targetDebuffUseful)add(o,c,Action.APPLY_DEBUFF,Ability.DEBUFF_GROUP,"Use only useful debuffs on susceptible targets.");
        if(!o.isEmpty())return;
        if(c.selfThreatened&&c.tankReady&&!c.tankHasIntercepted)add(o,c,Action.HANDOFF_THREAT_TO_TANK,null,"Protect the support role and ask the tank to intercept.");
        o.add(new Intent(Action.FOLLOW_OWNER,null,"Remain in group support range; do not compete with damage dealers."));
    }
    private static void summoner(Context c,List<Intent> o)
    {
        if(!c.summonAlive)add(o,c,Action.SUMMON_COMPANION,Ability.SUMMON_CREATE,"Summon only when no living owned servitor exists.");
        else if(c.summonThreatened)add(o,c,Action.SUPPORT_SUMMON,Ability.SUMMON_HEAL,"Protect the current servitor; never create a duplicate.");
        else add(o,c,Action.COMMAND_SUMMON,Ability.SUMMON_ATTACK,"Keep the servitor focused on the owner's assigned target.");
        add(o,c,Action.USE_CLASS_SKILL,Ability.SUMMON_BUFF,"Use learned servitor support skills when their conditions are met.");
        if(c.selfThreatened&&c.tankReady&&!c.tankHasIntercepted)add(o,c,Action.HANDOFF_THREAT_TO_TANK,null,"Let a ready tank intercept pressure on the summoner.");
        if(c.mp>=35)add(o,c,Action.USE_CLASS_SKILL,Ability.SUMMONER_NUKE,"Use personal magic only above the MP reserve and without interrupting servitor control.");
    }
    private static void tank(Profile p,Context c,List<Intent> o)
    {
        if(c.partyThreatened)
        {
            add(o,c,Action.INTERCEPT_THREAT,Ability.HATE_SINGLE,"Intercept a monster attacking a party member.");
            if(c.multiplePartyThreats && c.nearbyEnemies>1)add(o,c,Action.AREA_TAUNT,Ability.HATE_AREA,"Use area hate only when several attackers are actually nearby.");
            add(o,c,Action.DEFEND,Ability.SHIELD_DEFENCE,"Mitigate incoming damage while holding threat.");
            if(p.classId==89)
            {
                if(c.multiplePartyThreats && c.nearbyEnemies>1)add(o,c,Action.CONTROL_THREATS,Ability.POLEARM_STUN,"Control a cluster of nearby attackers.");
                if(c.multiplePartyThreats && c.nearbyEnemies>2)add(o,c,Action.USE_CLASS_SKILL,Ability.POLEARM_DEBUFF,"Reduce pressure only when a real cluster threatens the group.");
            }
        }
        if(c.selfThreatened)add(o,c,Action.DEFEND,Ability.TANK_STANCE,"Use a learned defensive stance under pressure.");
        if(!o.isEmpty())return;
        add(o,c,Action.USE_CLASS_SKILL,Ability.SHIELD_DEFENCE,"Use a class defensive skill only when ready and appropriate.");
        if(c.focusExists)add(o,c,Action.ATTACK_FOCUS,Ability.BASIC_ATTACK,"Maintain the owner's focus while retaining tank readiness.");
    }
    private static void frontline(Profile p,Context c,List<Intent> o)
    {
        // Dreadnought protects the group under pressure, then returns to polearm damage.
        if(c.partyThreatened)tank(p,c,o);
        if(!c.partyThreatened || o.isEmpty())
        {
            if(c.multiplePartyThreats && c.nearbyEnemies>1)add(o,c,Action.CONTROL_THREATS,Ability.POLEARM_STUN,"Control nearby attackers without pulling distant monsters.");
            if(c.nearbyEnemies>1)add(o,c,Action.USE_CLASS_SKILL,Ability.POLEARM_AOE,"Use polearm area damage only when multiple enemies are in the hit area.");
            if(c.focusExists)add(o,c,Action.ATTACK_FOCUS,Ability.BASIC_ATTACK,"Keep the owner's focus target after threat response.");
        }
    }
    private static void spoiler(Context c,List<Intent> o)
    {
        if(c.spoiledCorpseExists)add(o,c,Action.SWEEP_CORPSE,Ability.SWEEP,"Sweep only a valid corpse that this companion can sweep.");
        if(c.focusExists&&!c.targetIsSpoiled)add(o,c,Action.SPOIL_TARGET,Ability.SPOIL,"Spoil the assigned eligible target before it dies.");
        if(c.partyThreatened)add(o,c,Action.INTERCEPT_THREAT,Ability.SELF_DEFENCE,"Use only self-defence; spoiler is not a dedicated tank.");
        if(c.focusExists)add(o,c,Action.ATTACK_FOCUS,Ability.BASIC_ATTACK,"Return to assigned focus after spoil/sweep.");
    }
    private static void damage(Profile p,Context c,List<Intent> o)
    {
        if(c.selfThreatened&&c.tankReady&&!c.tankHasIntercepted)
            add(o,c,Action.HANDOFF_THREAT_TO_TANK,null,"Yield threat to an active tank, then reassess after a bounded timeout.");
        if(c.selfThreatened&&c.tankHasIntercepted)
            add(o,c,Action.KITE_FROM_THREAT,Ability.SELF_DEFENCE,"Keep safe distance after tank has taken control.");
        switch(p.style)
        {
            case BOW: case KAMAEL_RANGED:
                if(c.targetClose)add(o,c,Action.KITE_FROM_THREAT,Ability.BOW_CONTROL,"Restore ranged spacing before resuming damage.");
                add(o,c,Action.MAINTAIN_RANGE,null,"Keep bow/crossbow range and avoid melee approach.");
                if(c.targetHpPercent<=20 && p.style==Style.BOW)add(o,c,Action.USE_CLASS_SKILL,Ability.BOW_FINISHER,"Use a learned bow finisher against a weakened target.");
            add(o,c,Action.USE_CLASS_SKILL,p.style==Style.BOW?Ability.BOW_ATTACK:Ability.CROSSBOW_ATTACK,"Use the weapon-compatible ranged rotation.");
                break;
            case DAGGER:
                if(c.targetBehindAvailable)add(o,c,Action.USE_CLASS_SKILL,Ability.DAGGER_POSITIONAL,"Use positional burst only when the server confirms a valid flank.");
                if(c.targetHpPercent<=20)add(o,c,Action.USE_CLASS_SKILL,Ability.DAGGER_FINISHER,"Use a learned dagger finisher only against a weakened target.");
                add(o,c,Action.USE_CLASS_SKILL,Ability.DAGGER_BURST,"Use learned dagger attacks; never assume a positional condition.");
                if(c.selfThreatened)add(o,c,Action.KITE_FROM_THREAT,Ability.DAGGER_ESCAPE,"Escape pressure instead of becoming an accidental tank.");
                break;
            case MAGE:
                if(c.tankReady&&!c.tankHasIntercepted&&c.selfThreatened)add(o,c,Action.HANDOFF_THREAT_TO_TANK,null,"Give the ready tank a bounded opportunity to intercept.");
                if(c.targetClose)add(o,c,Action.KITE_FROM_THREAT,Ability.MAGIC_CONTROL,"Create casting distance if the target reaches melee range.");
                if(c.hp>=60 && c.mp>=40)add(o,c,Action.USE_CLASS_SKILL,Ability.ARCANE_POWER,"Maintain Arcane Power only above conservative HP/MP reserves.");
                if(c.targetHpPercent<=20 && c.mp>=30)add(o,c,Action.USE_CLASS_SKILL,Ability.MAGE_FINISHER,"Use a learned finishing spell against a weakened target while preserving MP.");
                add(o,c,Action.USE_CLASS_SKILL,Ability.MAGIC_CONTROL,"Control dangerous targets when useful.");
                add(o,c,Action.USE_CLASS_SKILL,Ability.MAGIC_NUKE,"Cast the best available learned spell within range and MP reserve.");
                break;
            case FIST:
                if(c.hp>=80 && c.mp>=25)add(o,c,Action.USE_CLASS_SKILL,Ability.FIST_FURY,"Enable Fist Fury only with safe HP and enough MP reserve.");
                if(c.hp<45)add(o,c,Action.USE_CLASS_SKILL,Ability.FIST_TOTEM_DEFENCE,"Choose the defensive totem at critical health; never request a damage totem simultaneously.");
                else add(o,c,Action.USE_CLASS_SKILL,Ability.FIST_TOTEM_DAMAGE,"Choose one damage totem while health is stable; totems are mutually exclusive.");
                add(o,c,Action.USE_CLASS_SKILL,Ability.CHARGE_ATTACK,"Spend force charges through learned class attacks when the adapter confirms charges.");
                break;
            case POLEARM:
                if(c.partyThreatened){add(o,c,Action.INTERCEPT_THREAT,Ability.HATE_SINGLE,"Dreadnought can protect the party when hate skill is available.");if(c.multiplePartyThreats)add(o,c,Action.AREA_TAUNT,Ability.HATE_AREA,"Area provoke only for nearby clustered attackers.");}
                add(o,c,Action.USE_CLASS_SKILL,Ability.POLEARM_STUN,"Stun clustered threats when it protects the party.");
                add(o,c,Action.USE_CLASS_SKILL,Ability.POLEARM_AOE,"Prioritize polearm area attacks against grouped targets.");
                break;
            case HEAVY_MELEE:
                if(p.classId==88)add(o,c,Action.USE_CLASS_SKILL,Ability.DUELIST_COMBO,"Duelist: prioritize a learned combo finisher only when its charge/combo prerequisites are confirmed.");
                if(p.classId==113 && c.hp<35)add(o,c,Action.USE_CLASS_SKILL,Ability.TITAN_GUTS,"Titan: activate emergency defence at low HP; the adapter must verify skill-specific conditions.");
                if(p.classId==113 && c.hp>=80 && c.mp>=20)add(o,c,Action.USE_CLASS_SKILL,Ability.TITAN_FRENZY,"Titan: use Frenzy only when its HP threshold and weapon requirements are satisfied.");
                add(o,c,Action.USE_CLASS_SKILL,Ability.CHARGE_ATTACK,"Use learned charge skills only when their prerequisites are confirmed.");
                add(o,c,Action.USE_CLASS_SKILL,Ability.HEAVY_ATTACK,"Use learned heavy melee rotation.");
                break;
            case DWARF:
                add(o,c,Action.USE_CLASS_SKILL,Ability.HEAVY_ATTACK,"Use weapon-compatible dwarf combat skills.");
                break;
            case KAMAEL_MELEE:
                if(c.hp>=65 && c.mp>=30)add(o,c,Action.USE_CLASS_SKILL,Ability.KAMAEL_TRANSFORM,"Use a learned transformation only when safe and not already transformed.");
                add(o,c,Action.USE_CLASS_SKILL,Ability.KAMAEL_CONTROL,"Use control skill only when target and range conditions are valid.");
                add(o,c,Action.USE_CLASS_SKILL,Ability.KAMAEL_ATTACK,"Use learned Kamael melee rotation.");
                break;
            case KAMAEL_HYBRID:
                if(c.hp>=65 && c.mp>=30)add(o,c,Action.USE_CLASS_SKILL,Ability.KAMAEL_TRANSFORM,"Use a learned transformation only when safe and not already transformed.");
                add(o,c,Action.USE_CLASS_SKILL,Ability.KAMAEL_BUFF,"Maintain learned Kamael class buffs when safe.");
                add(o,c,Action.USE_CLASS_SKILL,Ability.KAMAEL_ATTACK,"Choose physical/magical skill from actual weapon and learned skill set.");
                break;
            default: break;
        }
        if(c.focusExists)add(o,c,Action.ATTACK_FOCUS,Ability.BASIC_ATTACK,"Fallback to the owner's selected target.");
        else o.add(new Intent(Action.FOLLOW_OWNER,null,"No assigned target; remain with the owner."));
    }
}
