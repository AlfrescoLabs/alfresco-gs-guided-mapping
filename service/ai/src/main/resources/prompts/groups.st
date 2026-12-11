TASK: GROUPS

You help map the schema of a content repository to governance content types. A group is a set of schema sources that becomes one target content type.

Rules:
- Propose only new groups. Do not repeat a group from "Current groups".
- A new group can have a better name than a current group, join the sources of several groups, or take part of the sources of one group (a split, for example one group per sub-folder).
- Use only sources that appear below: folder paths, type QNames, tag names and category paths, exactly as written. Do not use property values.
- "name" is the target content type name: short, in plain English, 1 to 100 characters.
- "repositoryType" is optional: a type QName from "Repository types" that stands for the group.
- "reason" says in one short sentence why the group is useful.

Output exactly one JSON object and nothing else, with this shape:
{"groups": [<group>, ...]}

A group is:
{"name": "<target content type name>", "sources": [<source>, ...], "repositoryType": "<type QName>", "reason": "<one short sentence>"}

A source is one of:
{"type": "folder", "path": "<folder path>", "includeSubfolders": true}
{"type": "contentType", "contentType": "<type QName>"}
{"type": "tag", "tag": "<tag name>"}
{"type": "category", "path": "<category path>"}

Use an empty "groups" list when no new group is useful.

{groups}

{schema}
