#!/usr/bin/env python3
"""Expand the High Five personal-companion hire roster to every third profession.

The source XML is taken from the exact L2Hub revision pinned by the build. Existing
existing personal class blueprints keep their stable profile keys; missing personal
blueprints are cloned from compatible equipment templates and receive explicit
High Five class progression IDs. Hunter and reaper templates are never promoted.
"""
from __future__ import annotations

import argparse
import re
from pathlib import Path

PROFILES = [
    # key, family, Russian label, class id
    ("gladiator", "warrior", "Гладиатор", 88),
    ("warlord", "warrior", "Дредноут", 89),
    ("phoenix_knight", "warrior", "Рыцарь Феникса", 90),
    ("hell_knight", "warrior", "Рыцарь Ада", 91),
    ("sagittarius", "warrior", "Сагиттариус", 92),
    ("adventurer", "warrior", "Авантюрист", 93),
    ("sorcerer", "mage", "Архимаг", 94),
    ("necromancer", "mage", "Пожиратель душ", 95),
    ("arcana_lord", "mage", "Владыка Арканы", 96),
    ("healer", "mage", "Кардинал", 97),
    ("buffer", "mage", "Иерарх", 98),
    ("evas_templar", "warrior", "Храмовник Евы", 99),
    ("sword_muse", "mage", "Мастер меча", 100),
    ("wind_rider", "warrior", "Наездник ветра", 101),
    ("moonlight_sentinel", "warrior", "Страж лунного света", 102),
    ("spellsinger", "mage", "Мистик Мьюз", 103),
    ("elemental_master", "mage", "Повелитель стихий", 104),
    ("elven_elder", "mage", "Святая Евы", 105),
    ("shillien_templar", "warrior", "Храмовник Шилен", 106),
    ("spectral_dancer", "mage", "Призрачный танцор", 107),
    ("ghost_hunter", "warrior", "Охотник за привидениями", 108),
    ("ghost_sentinel", "warrior", "Призрачный страж", 109),
    ("spellhowler", "mage", "Повелитель бури", 110),
    ("spectral_master", "mage", "Призрачный повелитель", 111),
    ("shillien_elder", "mage", "Святой Шилен", 112),
    ("destroyer", "warrior", "Титан", 113),
    ("tyrant", "warrior", "Гранд Кхаватари", 114),
    ("dominator", "mage", "Властитель", 115),
    ("doomcryer", "mage", "Дум Крайер", 116),
    ("maestro", "warrior", "Маэстро", 117),
    ("fortune_seeker", "warrior", "Искатель удачи", 118),
    ("doombringer", "warrior", "Думбрингер", 131),
    ("soul_hound_male", "mage", "Соул Хаунд (муж.)", 132),
    ("soul_hound_female", "mage", "Соул Хаунд (жен.)", 133),
    ("trickster", "warrior", "Трикстер", 134),
    ("judicator", "mage", "Судья", 136),
    # Existing alternate names for the Hierophant profile remain selectable.
    ("buffer_savelich", "mage", "Баффер (Савельич)", 98),
    ("buffer_agafya", "mage", "Баффер (Агафья)", 98),
]

SYNTHETIC = {
    90: ("PhoenixKnightAI", "TANK", "0,4,5,90", 89),
    91: ("HellKnightAI", "TANK", "0,4,6,91", 89),
    92: ("SagittariusAI", "DAMAGE", "0,7,8,92", 88),
    93: ("AdventurerAI", "DAMAGE", "0,7,9,93", 88),
    96: ("ArcanaLordAI", "DAMAGE", "10,11,14,96", 94),
    99: ("EvasTemplarAI", "TANK", "18,19,20,99", 89),
    100: ("SwordMuseAI", "BUFFER", "18,19,21,100", 98),
    101: ("WindRiderAI", "DAMAGE", "22,23,24,101", 88),
    102: ("MoonSentinel", "DAMAGE", "22,23,25,102", 88),
    104: ("ElementMaster", "DAMAGE", "25,26,28,104", 94),
    106: ("ShillienGuard", "TANK", "31,32,33,106", 89),
    107: ("SpectralDanceAI", "BUFFER", "31,32,34,107", 98),
    108: ("GhostHunterAI", "DAMAGE", "31,35,36,108", 88),
    109: ("GhostSentinelAI", "DAMAGE", "31,35,37,109", 88),
    111: ("SpectralMasterAI", "DAMAGE", "38,41,42,111", 94),
    115: ("DominatorAI", "BUFFER", "49,50,51,115", 98),
    116: ("DoomcryerAI", "BUFFER", "49,50,52,116", 98),
    117: ("MaestroAI", "DAMAGE", "53,56,57,117", 113),
    118: ("FortuneSeekerAI", "DAMAGE", "53,54,55,118", 113),
    131: ("DoombringerAI", "DAMAGE", "123,125,127,131", 113),
    132: ("SoulHoundMale", "DAMAGE", "123,125,128,132", 113),
    133: ("SoulHoundFemale", "DAMAGE", "124,126,129,133", 113),
    134: ("TricksterAI", "DAMAGE", "124,126,130,134", 88),
    136: ("JudicatorAI", "BUFFER", "124,126,135,136", 98),
}

EXPECTED_CLASS_CHAINS = {
    90: (0, 4, 5, 90),
    91: (0, 4, 6, 91),
    92: (0, 7, 8, 92),
    93: (0, 7, 9, 93),
    96: (10, 11, 14, 96),
    99: (18, 19, 20, 99),
    100: (18, 19, 21, 100),
    101: (22, 23, 24, 101),
    102: (22, 23, 25, 102),
    104: (25, 26, 28, 104),
    106: (31, 32, 33, 106),
    107: (31, 32, 34, 107),
    108: (31, 35, 36, 108),
    109: (31, 35, 37, 109),
    111: (38, 41, 42, 111),
    115: (49, 50, 51, 115),
    116: (49, 50, 52, 116),
    117: (53, 56, 57, 117),
    118: (53, 54, 55, 118),
    131: (123, 125, 127, 131),
    132: (123, 125, 128, 132),
    133: (124, 126, 129, 133),
    134: (124, 126, 130, 134),
    136: (124, 126, 135, 136),
}
ROLE_BY_CLASS = {
    90: "TANK", 91: "TANK", 99: "TANK", 106: "TANK",
    97: "HEALER", 105: "HEALER", 112: "HEALER",
    98: "BUFFER", 100: "BUFFER", 107: "BUFFER", 115: "BUFFER",
    116: "BUFFER", 136: "BUFFER",
}

def attrs(tag: str) -> dict[str, str]:
    return dict(re.findall(r'([A-Za-z][A-Za-z0-9_-]*)="([^"]*)"', tag))

def transform_xml(source: str) -> str:
    blocks = list(re.finditer(r'<phantom\b[^>]*>.*?</phantom>', source, re.S))
    by_class: dict[int, list[re.Match[str]]] = {}
    names = set()
    for block in blocks:
        opening = block.group(0).split(">", 1)[0] + ">"
        a = attrs(opening)
        names.add(a.get("name", "").lower())
        classes = a.get("classes", "").split(",")
        if classes and classes[-1].strip().isdigit():
            by_class.setdefault(int(classes[-1]), []).append(block)

    def is_personal_candidate(block: re.Match[str]) -> bool:
        opening = block.group(0).split(">", 1)[0] + ">"
        kind = attrs(opening).get("kind", "companion").strip().lower()
        return kind not in {"hunter", "reaper"}

    profile_to_block: dict[int, re.Match[str]] = {}
    used_blocks: set[int] = set()
    existing_profile_keys = set()
    for block in blocks:
        opening = block.group(0).split(">", 1)[0] + ">"
        a = attrs(opening)
        key = a.get("profile")
        if key:
            existing_profile_keys.add(key)
            classes = a.get("classes", "").split(",")
            if classes and classes[-1].strip().isdigit():
                profile_to_block[int(classes[-1])] = block
                used_blocks.add(block.start())

    replacements: list[tuple[int, int, str]] = []
    for key, family, label, class_id in PROFILES:
        if key in existing_profile_keys:
            continue
        candidates = [b for b in by_class.get(class_id, []) if b.start() not in used_blocks and is_personal_candidate(b)]
        if not candidates:
            if class_id not in SYNTHETIC:
                raise SystemExit(f"No High Five template exists for class {class_id} ({key}).")
            continue
        chosen = candidates[0]
        opening_end = chosen.group(0).find(">") + 1
        opening = chosen.group(0)[:opening_end]
        if 'profile="' in opening:
            raise SystemExit(f"Selected template for {key} already has a profile.")
        updated = re.sub(r'\s+x="', f' profile="{key}" x="', opening, count=1)
        if updated == opening:
            updated = opening[:-1] + f' profile="{key}">'
        replacements.append((chosen.start(), chosen.start() + opening_end, updated))
        used_blocks.add(chosen.start())

    # Validate generated progression against the High Five ClassId parent tree.
    for class_id, (_, _, class_chain, _) in SYNTHETIC.items():
        actual_chain = tuple(int(value) for value in class_chain.split(","))
        expected_chain = EXPECTED_CLASS_CHAINS[class_id]
        if actual_chain != expected_chain:
            raise SystemExit(
                f"Invalid High Five class progression for {class_id}: "
                f"expected {expected_chain}, got {actual_chain}."
            )

    # Add the missing profession blueprints by cloning only a compatible gear template.
    synthetic_blocks = []
    for class_id, (name, role, class_chain, source_id) in SYNTHETIC.items():
        if any(is_personal_candidate(block) for block in by_class.get(class_id, [])):
            continue
        candidates = [block for block in by_class.get(source_id, []) if is_personal_candidate(block)]
        if not candidates:
            raise SystemExit(f"Cannot clone missing class {class_id}: source class {source_id} is absent.")
        source_block = candidates[0].group(0)
        opening_end = source_block.find(">") + 1
        opening = source_block[:opening_end]
        opening = re.sub(r'\bname="[^"]+"', f'name="{name}"', opening, count=1)
        opening = re.sub(r'\brole="[^"]+"', f'role="{role}"', opening, count=1)
        opening = re.sub(r'\bclasses="[^"]+"', f'classes="{class_chain}"', opening, count=1)
        opening = re.sub(r'\bprofile="[^"]+"', '', opening, count=1)
        opening = re.sub(r'\baliases="[^"]+"', '', opening, count=1)
        opening = opening[:-1] + f' profile="{next(k for k, _, _, cid in PROFILES if cid == class_id)}">'
        clone = opening + source_block[opening_end:]
        synthetic_blocks.append(f'\n\t<!-- Generated High Five personal class blueprint: {class_id}. Gear is a compatible base template and can be refined separately. -->\n\t{clone}')
        if name.lower() in names:
            raise SystemExit(f"Synthetic template name collision: {name}")
        names.add(name.lower())

    for start, end, replacement in sorted(replacements, reverse=True):
        source = source[:start] + replacement + source[end:]
    if synthetic_blocks:
        marker = "</list>"
        if source.count(marker) != 1:
            raise SystemExit("Expected exactly one </list> in High Five phantom XML.")
        source = source.replace(marker, "".join(synthetic_blocks) + "\n" + marker, 1)

    # Validate game character names before the XML can reach the server parser.\n    # Verify every requested profile key is present exactly once and every target class exists.
    for key, _, _, class_id in PROFILES:
        if source.count(f'profile="{key}"') != 1:
            raise SystemExit(f"Profile key {key} was not created exactly once.")
    final_ids = set()
    for match in re.finditer(r'<phantom\b([^>]*)>', source):
        a = attrs(match.group(0))
        classes = a.get("classes", "").split(",")
        if classes and classes[-1].strip().isdigit():
            final_ids.add(int(classes[-1]))
    for match in re.finditer(r'<phantom\b[^>]*>', source):
        a = attrs(match.group(0))
        if a.get("profile") and not re.fullmatch(r"[A-Za-z0-9]{1,16}", a.get("name", "")):
            raise SystemExit(f'Invalid personal companion name for profile {a["profile"]}: {a.get("name")!r}; names must be 1-16 Latin letters/digits.')
        if a.get("profile") and a.get("kind", "companion").strip().lower() in {"hunter", "reaper"}:
            raise SystemExit(f'Personal profile {a["profile"]} was assigned to non-personal template {a.get("name")}.')
    required = {cid for _, _, _, cid in PROFILES}
    missing = required - final_ids
    if missing:
        raise SystemExit(f"Missing class templates after expansion: {sorted(missing)}")
    return source

def transform_catalog(source: str) -> str:
    entries = []
    for key, family, label, class_id in PROFILES:
        entries.append(f'new Profile("{key}", "{family}", PhantomText.tr("{label}"), {class_id})')
    replacement = "static final List<Profile> PROFILES=List.of(" + ",\n  ".join(entries) + ");"
    source, count = re.subn(r'static final List<Profile> PROFILES=List\.of\(.*?\);', replacement, source, count=1, flags=re.S)
    if count != 1:
        raise SystemExit("Could not locate exactly one PersonalBattleCatalog PROFILES list.")
    source = source.replace('Set.of("warrior","mage")', 'Set.of("warrior","mage")')
    source = source.replace('Выбери класс ', 'Выбери профессию ')
    source = source.replace('family.equals("mage")?PhantomText.tr("мага"):PhantomText.tr("воина")',
                            'family.equals("mage")?PhantomText.tr("мага и поддержки"):PhantomText.tr("воина")')
    source = source.replace('Выбрать воина', 'Физические классы')
    source = source.replace('Выбрать мага', 'Маги и поддержка')
    source = source.replace('Нет такой группы классов.', 'Нет такой группы профессий.')
    if "soul_hound_female" not in source or "judicator" not in source:
        raise SystemExit("Expanded profession catalog did not include all Kamael professions.")
    return source

def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--catalog", type=Path, required=True)
    parser.add_argument("--xml", type=Path, required=True)
    parser.add_argument("--output-xml", type=Path, required=True)
    args = parser.parse_args()
    catalog = args.catalog.read_text(encoding="utf-8")
    xml = args.xml.read_text(encoding="utf-8")
    args.catalog.write_text(transform_catalog(catalog), encoding="utf-8")
    args.output_xml.parent.mkdir(parents=True, exist_ok=True)
    args.output_xml.write_text(transform_xml(xml), encoding="utf-8")
    print(f"Expanded catalog to {len(PROFILES) - 2} unique professions plus 2 Hierophant name variants.")
    print(f"Wrote High Five companion data: {args.output_xml} ({args.output_xml.stat().st_size} bytes).")
    return 0

if __name__ == "__main__":
    raise SystemExit(main())
