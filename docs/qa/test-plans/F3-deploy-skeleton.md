# Test Plan: F3-deploy-skeleton
> Source: `feature_list.json` F3; DECISIONS.md "Deploy on one EC2 instance
> with docker-compose" and "Demo is served over plain HTTP"; ARCHITECTURE.md
> "System shape". Depth: standard. Date: 2026-12-17.

## Behaviour

A push to `main` whose `check` job passes builds the Dockerfile for
`linux/amd64` and pushes `ghcr.io/<owner-lowercase>/client-document-search`
as `latest` and as the commit SHA; pull requests and other branches build
nothing. On EC2, compose pulls that image and starts it without building,
in the `demo` profile, with the JVM heap capped at 512 MB, and serves
`POST /clients` behind the access key. `docs/DEPLOY.md` gives the human the
exact steps.

## Assumptions

- The deploy itself (AWS, the SSM session, `.env` on the instance) is the human's step.
- The GitHub repository exists, public and empty; the first push is the
  human's.

## Scenarios

None is test-first (feature notes: "verified by running it").

| ID | Check | Priority | Level | Defect it catches |
| --- | --- | --- | --- | --- |
| V1 | `actionlint .github/workflows/ci.yml` passes | P1 | static | workflow syntax or expression error |
| V2 | `publish` needs `check` and runs only for `push` on `refs/heads/main`; GitHub shows it succeeded on main; skipped on a branch if one is pushed, otherwise the `if:` is reviewed | P1 | system (GitHub) | publishing from a red build or any branch |
| V3 | owner is lower-cased before tagging; the step run locally on `DmitriGusarov` gives `dmitrigusarov` | P1 | unit + system | GHCR rejects upper-case names |
| V4 | `docker buildx build --platform linux/amd64` locally; image architecture is `amd64` | P1 | build | image that does not run on t3.small |
| V5 | EC2 simulation: `APP_IMAGE` set, `up -d --no-build`, `demo` profile, access key, placeholder-shaped OpenAI key: healthy; `e2e.sh` with key passes; no key gives 401 | P1 | system | image that fails to start or serves without the key |
| V6 | `MaxHeapSize` inside the container is 512 MB with the cap, and differs without it | P1 | runtime | uncapped JVM competing with Postgres on 2 GB |
| V7 | `up --no-build` with a missing `APP_IMAGE` fails instead of building | P2 | runtime | EC2 running Gradle and running out of memory |
| V8 | `docker compose ps` shows no published 5432 | P2 | runtime | database open on the public address |
| V9 | the compose commands in `DEPLOY.md` run verbatim locally, including the rollback to a `:<sha>` tag; AWS steps reviewed by reading | P2 | doc | broken instructions on the instance |
| V11 | anonymous pull (empty `DOCKER_CONFIG`) of the GHCR image: denied before the package is public, works after | P1 | system | EC2 cannot pull without a login |
| V12 | only `publish` has `packages: write`; no secret other than `GITHUB_TOKEN`; the image holds no `.env` even when one exists in the build context | P1 | static + build | a token or key leaking through CI or the public image |
| V13 | the security group has exactly one inbound rule, 8080 from 0.0.0.0/0 (no SSH: access is through SSM); `DEPLOY.md` creates it that way, and the human sends the `aws ec2 describe-security-groups` result after creating it. Changed 2026-12-21 from "app port to all and SSH to one IP" when the human moved the deploy to SSM | P1 | doc + human | SSH or 5432 open to the internet |
| V14 | both services have `restart: unless-stopped`; killing the JVM in the container brings the app back healthy | P2 | runtime | demo down after a crash or instance reboot |
| V15 | `docker stats` after `e2e.sh`: app plus db well under 2 GB | P2 | runtime | t3.small running out of memory |
| V10 | after the human deploys: `e2e.sh http://<ec2-ip>:8080 <key>` passes and `POST /clients` without a key prints 401 | P1 | system (demo) | demo not working |

## Review (qa-pilot:plan-tests, review mode)

Added V11-V15 and the branch-skip and rollback sides of V2 and V9 after
checking the plan against DECISIONS.md and the feature notes.

## Out of scope

- Deploying from CI (rejected in DECISIONS.md).
- HTTPS (rejected in DECISIONS.md).
- Load or memory soak on t3.small.

## Automation notes

- V1, V3-V9 run on this machine; V2 after the human pushes; V10 after the
  human deploys.
