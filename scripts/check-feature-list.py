#!/usr/bin/env python3
"""Validate feature_list.json against the MeetClient harness rules.

Enforces STA-06 (required fields), STA-07 (four states, at most one active)
and STA-08 (passing requires evidence). Wire it into the repo's `check`
command so the rules are enforced mechanically, not remembered.

Usage: check-feature-list.py [path/to/feature_list.json]
Exit code 0 = valid, 1 = violations found, 2 = file unreadable.
"""

import json
import sys

STATES = ("not_started", "active", "blocked", "passing")
REQUIRED = ("id", "behavior", "verification", "state", "evidence")


def problem(what, why, fix):
    return f"ERROR: {what}\nWHY:   {why}\nFIX:   {fix}\n"


def validate(data):
    problems = []
    features = data.get("features") if isinstance(data, dict) else None
    if not isinstance(features, list) or not features:
        return [problem(
            'no "features" array found',
            "the feature list is the single source of scope (STA-06)",
            'use the shape {"features": [{...}, ...]} from the template',
        )]

    seen = set()
    active = []
    for index, item in enumerate(features):
        if not isinstance(item, dict):
            problems.append(problem(
                f"feature #{index + 1} is not an object",
                "every feature needs id, behavior, verification, state, evidence (STA-06)",
                "replace it with an object that has those five fields",
            ))
            continue
        fid = item.get("id") or f"#{index + 1}"

        for field in REQUIRED:
            if field not in item:
                problems.append(problem(
                    f'feature {fid} has no "{field}" field',
                    "a feature without behavior, verification and state cannot be scheduled or judged (STA-06)",
                    f'add "{field}" to feature {fid}',
                ))

        if fid in seen:
            problems.append(problem(
                f"duplicate feature id {fid}",
                "evidence and handoffs refer to features by id",
                "give each feature a unique id",
            ))
        seen.add(fid)

        if not item.get("behavior"):
            problems.append(problem(
                f"feature {fid} has an empty behavior",
                "the behavior is what tells the agent what to build (STA-06)",
                "describe the user-visible behavior in one sentence",
            ))
        if not item.get("verification"):
            problems.append(problem(
                f"feature {fid} has no verification",
                'without a verification the agent invents its own meaning of "done" (STA-06)',
                "add the exact command or steps that prove the behavior",
            ))

        state = item.get("state")
        if state is not None and state not in STATES:
            problems.append(problem(
                f'feature {fid} has state "{state}"',
                "only four states exist (STA-07)",
                "use one of: " + ", ".join(STATES),
            ))
        if state == "active":
            active.append(fid)
        if state == "passing" and not item.get("evidence"):
            problems.append(problem(
                f"feature {fid} is passing with no evidence",
                "passing is allowed only after verification ran and was recorded (STA-08)",
                f'run the verification for {fid}, record the result in "evidence", '
                'or set the state back to "active"',
            ))
        if state == "blocked" and not item.get("notes"):
            problems.append(problem(
                f"feature {fid} is blocked with no explanation",
                "the next session needs to know what the blocker is",
                'describe the blocker in "notes"',
            ))

    if len(active) > 1:
        problems.append(problem(
            f"{len(active)} features are active: " + ", ".join(active),
            "only one feature may be in progress at a time (STA-07)",
            'finish or block the current feature; set the others back to "not_started"',
        ))
    return problems


def main():
    path = sys.argv[1] if len(sys.argv) > 1 else "feature_list.json"
    try:
        with open(path, encoding="utf-8") as handle:
            data = json.load(handle)
    except (OSError, ValueError) as error:
        sys.stderr.write(problem(
            f"cannot read {path}: {error}",
            "the feature list must be valid, machine-readable JSON (STA-06)",
            "restore the file from git or fix the JSON syntax",
        ))
        return 2

    problems = validate(data)
    if problems:
        sys.stderr.write("\n".join(problems))
        return 1

    features = data["features"]
    counts = {state: sum(1 for f in features if f.get("state") == state) for state in STATES}
    summary = ", ".join(f"{count} {state}" for state, count in counts.items())
    print(f"OK: {path}: {len(features)} features ({summary})")
    return 0


if __name__ == "__main__":
    sys.exit(main())
