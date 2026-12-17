# Session handoff

Written 2026-12-17 because F3-deploy-skeleton is still `active`.

## Where it stands

- Commit `de38543`: the CI `publish` job, the heap cap and restart policy
  in `docker-compose.yml`, `docs/DEPLOY.md`, the test plan
  `docs/qa/test-plans/F3-deploy-skeleton.md`.
- Verified locally: V1 and V3-V9, V12, V14, V15 of the plan (actionlint,
  amd64 build, compose with `--no-build` in the `demo` profile, e2e, 401,
  heap, restart, memory, `.env` kept out of the build context, the
  DEPLOY.md steps in a scratch project).
- Not verified yet, all waiting on the human:
  - V2: the `publish` job on GitHub (needs the first `git push`);
  - V11: anonymous pull after the package is made public;
  - V13: the security group (`describe-security-groups` output);
  - V10: `e2e.sh` against the EC2 address.

## Next steps

1. After the human pushes: `gh run list --workflow ci.yml --branch main --limit 1`
   and, if `publish` failed, `gh run view <id> --log-failed`.
2. After the package is public: the anonymous pull from DEPLOY.md.
3. After the deploy: `./scripts/e2e.sh http://<ec2-ip>:8080 <access-key>`
   and the 401 `curl`, then record evidence and mark F3 `passing`
   (no tests in F3, so the qa-pilot audit and JaCoCo steps do not apply).

## Watch out

- Port 8080 on this machine is held by a process outside the repo; local
  compose runs used `-f <scratch>/port-override.yml` mapping 18080.
