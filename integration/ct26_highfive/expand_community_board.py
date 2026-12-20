#!/usr/bin/env python3
"""Give the existing Alt+B companion page a wide layout without changing .buddy."""
from pathlib import Path
import sys

path = Path(sys.argv[1])
source = path.read_text(encoding="utf-8")

old_return = "\t\tcommands(sb);\n\t\treturn sb.toString();"
new_return = "\t\tcommands(sb);\n\t\tfinal String html = sb.toString();\n\t\treturn isCommunityBoard(bypass) ? expandCommunityBoard(html) : html;"
if source.count(old_return) != 1:
    raise SystemExit(f"Expected one PhantomUi.render return block, found {source.count(old_return)}.")
source = source.replace(old_return, new_return, 1)

marker = "\t/**\n\t * Свой напарник: состояние и все кнопки.\n\t */"
helpers = """\t/** True for the dedicated Alt+B Community Board route; .buddy keeps its compact NPC window. */
\tprivate static boolean isCommunityBoard(String bypass)
\t{
\t\treturn (bypass != null) && (bypass.startsWith("_bbshubbuddy") || bypass.startsWith("_bbsmemo"));
\t}

\t/** Widen only the Community Board presentation; all buttons keep the same server handlers. */
\tprivate static String expandCommunityBoard(String html)
\t{
\t\treturn html.replace("width=280", "width=700")
\t\t\t.replace("width=195", "width=430")
\t\t\t.replace("width=85 height=21", "width=110 height=24");
\t}

"""
if source.count(marker) != 1:
    raise SystemExit("Could not locate the unique full companion card insertion point.")
source = source.replace(marker, helpers + marker, 1)

path.write_text(source, encoding="utf-8")
print("Community Board companion and Memo pages widened to 700px; .buddy NPC window remains unchanged.")
