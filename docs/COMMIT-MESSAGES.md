# Commit messages

Read when: writing a commit message, or deciding what goes into one commit.

Taken from the Ikigai take-home (`DmitriGusarov/time-deposit-take-home-kata`):
the rule in its `CLAUDE.md`, and the conventions its 62 commits actually
follow.

## What goes into a commit

- One logical change per commit. Tests pass at every commit.
- A change and the test that pins it go in the same commit, unless the test
  is committed first on purpose (a characterization test before a
  refactoring).
- Docs that the change makes wrong are fixed in the same commit.

## Subject line

- Imperative mood, sentence case, no trailing period.
- At most 72 characters (the Ikigai commits stayed under 70).
- No type prefixes such as `feat:` or `fix:`. Plain words that say the
  outcome: "Test the day before, at and after every interest boundary",
  "Give TimeDepositApiIT its own test data".
- Name the class, test or document when that is what changed.

## Body

- Separated from the subject by a blank line, wrapped at about 72 columns,
  written as prose, not bullets.
- Explains why. Usually in this order:
  1. what was wrong, missing or risky before the change;
  2. what changed;
  3. the evidence that it works, when there is one: a test that now fails
     without the change, a measured value, a command result.
- Concrete over general: name the values, tests and files involved, and refer
  to earlier commits by their short hash.
- Short. Two to six lines is typical; a one-line fix may need only one or two
  sentences.

## Trailer

A commit drafted or made with Claude Code ends with a blank line and:

```
Co-Authored-By: Claude <noreply@anthropic.com>
```

Use the exact trailer Claude Code writes for the model in use.

## Example

```
Check the balances the service saves, not the objects

The fake port kept the saved TimeDeposit objects, which the calculator
mutates, so calling saveBalances before updateBalance still passed: only
the Docker-based TimeDepositApiIT caught it. The fake now records the
balances at the moment of the save; with the two calls swapped the test
fails (1000.00 instead of 1000.83).

Co-Authored-By: Claude <noreply@anthropic.com>
```
