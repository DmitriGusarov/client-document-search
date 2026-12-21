# Deploy the demo on EC2

Read when: deploying, updating, rolling back or stopping the demo.

Every step here is the human's (CLAUDE.md, "Human-only actions"). The design
is in DECISIONS.md, "Deploy on one EC2 instance with docker-compose",
"Instance access through SSM, no SSH" and "Demo is served over plain
HTTP": one t3.small in `eu-north-1`, reached through SSM Session Manager,
the app image from GHCR, Postgres in a container, plain HTTP behind the
access key.

## What CI does

Every push to `main` whose `check` job passes publishes a `linux/amd64` image:

- `ghcr.io/dmitrigusarov/client-document-search:latest`
- `ghcr.io/dmitrigusarov/client-document-search:<commit-sha>`

CI never deploys. Check the last run with:

```bash
gh run list --workflow ci.yml --branch main --limit 1
```

## Once: make the image public

After the first successful `publish` job, open
<https://github.com/users/DmitriGusarov/packages/container/client-document-search/settings>,
then "Change visibility" and choose Public. The image holds no secrets: the
build context excludes `.env` (`.dockerignore`). Check from any machine
that it pulls without a login:

```bash
DOCKER_CONFIG=$(mktemp -d) docker pull ghcr.io/dmitrigusarov/client-document-search:latest
```

## Once: create the instance

Run in AWS CloudShell in `eu-north-1` (Stockholm), or from your machine
with the AWS CLI logged in. It uses the default VPC. There is no key pair
and no SSH: the instance is reached through SSM Session Manager (DECISIONS.md,
"Instance access through SSM, no SSH"), which needs Default Host Management
turned on in the account (Systems Manager, Fleet Manager, "Configure
Default Host Management Configuration"). Docker and the clone come from a
user-data script at first boot.

```bash
REGION=eu-north-1

cat > user-data.sh <<'EOF'
#!/bin/bash
set -euxo pipefail
curl -fsSL https://get.docker.com | sh
usermod -aG docker ubuntu
sudo -u ubuntu git clone https://github.com/DmitriGusarov/client-document-search.git \
  /home/ubuntu/client-document-search
EOF

SG=$(aws ec2 create-security-group --region "$REGION" --group-name search-demo \
  --description "client-document-search demo" --query GroupId --output text)
# The one inbound rule: the app port, open to reviewers. No 22, no 5432.
aws ec2 authorize-security-group-ingress --region "$REGION" --group-id "$SG" \
  --protocol tcp --port 8080 --cidr 0.0.0.0/0

AMI=$(aws ssm get-parameter --region "$REGION" \
  --name /aws/service/canonical/ubuntu/server/24.04/stable/current/amd64/hvm/ebs-gp3/ami-id \
  --query Parameter.Value --output text)
ID=$(aws ec2 run-instances --region "$REGION" --image-id "$AMI" \
  --instance-type t3.small --security-group-ids "$SG" \
  --metadata-options HttpTokens=required,HttpEndpoint=enabled \
  --user-data file://user-data.sh \
  --block-device-mappings 'DeviceName=/dev/sda1,Ebs={VolumeSize=20,VolumeType=gp3}' \
  --tag-specifications 'ResourceType=instance,Tags=[{Key=Name,Value=search-demo}]' \
  --query 'Instances[0].InstanceId' --output text)
aws ec2 wait instance-running --region "$REGION" --instance-ids "$ID"

# An Elastic IP, so the address survives a stop and start.
ALLOC=$(aws ec2 allocate-address --region "$REGION" --domain vpc \
  --query AllocationId --output text)
aws ec2 associate-address --region "$REGION" --instance-id "$ID" --allocation-id "$ALLOC"
IP=$(aws ec2 describe-addresses --region "$REGION" --allocation-ids "$ALLOC" \
  --query 'Addresses[0].PublicIp' --output text)
echo "$ID $IP"

# Shows exactly one rule: 8080 from 0.0.0.0/0.
aws ec2 describe-security-groups --region "$REGION" --group-ids "$SG" \
  --query 'SecurityGroups[0].IpPermissions[].[FromPort,IpRanges[].CidrIp]'

# "Online" once the SSM agent has registered (can take a few minutes).
aws ssm describe-instance-information --region "$REGION" \
  --filters "Key=InstanceIds,Values=$ID" --query 'InstanceInformationList[].PingStatus'
```

## Open a session

From CloudShell (the Session Manager plugin is preinstalled), or from a
machine with the AWS CLI and the Session Manager plugin:

```bash
aws ssm start-session --region eu-north-1 --target <instance-id>
```

The session starts as `ssm-user` in `sh`. Switch to `ubuntu`, which owns
the clone and is in the `docker` group, and check that user data finished:

```bash
sudo -iu ubuntu
cloud-init status --wait     # "status: done"; log in /var/log/cloud-init-output.log
cd client-document-search
```

Every command below runs there, as `ubuntu`.

## Once: create .env

```bash
umask 077
cat > .env <<EOF
OPENAI_API_KEY=<your OpenAI key>
POSTGRES_PASSWORD=$(openssl rand -hex 16)
APP_SECURITY_ACCESS_KEY=$(openssl rand -hex 24)
SPRING_PROFILES_ACTIVE=demo
APP_IMAGE=ghcr.io/dmitrigusarov/client-document-search:latest
EOF
```

Replace `<your OpenAI key>` in an editor (`nano .env`) instead of typing it
into the command line, so it stays out of the shell history. If Session
Manager logs sessions (to S3 or CloudWatch), anything printed in the
session is logged too: do not `cat .env`. The `demo` profile refuses to
start without the access key or with a placeholder OpenAI key. Read the
access key with `grep APP_SECURITY_ACCESS_KEY .env` when you need to share
it with reviewers; it never goes into the repo. `POSTGRES_PASSWORD` must
be set before the first start and not changed afterwards (`.env.example`).

## Deploy or update

In a session (see "Open a session"), as `ubuntu` in `client-document-search`:

```bash
git pull
docker compose pull
docker compose up -d --no-build
docker compose ps
```

`--no-build` matters: building would run Gradle next to Postgres on 2 GB.
Both containers restart on their own after a crash or a reboot
(`restart: unless-stopped`). The JVM heap is capped at 512 MB in
`docker-compose.yml`.

Then, from your machine, with the Elastic IP:

```bash
IP=<elastic-ip>
./scripts/e2e.sh http://"$IP":8080 <access-key>
curl -s -o /dev/null -w '%{http_code}\n' -X POST http://"$IP":8080/clients \
  -H 'Content-Type: application/json' -d '{}'   # prints 401
```

## Roll back

In a session, point `APP_IMAGE` in `.env` at an earlier commit's tag, then
pull and start:

```bash
sed -i 's|^APP_IMAGE=.*|APP_IMAGE=ghcr.io/dmitrigusarov/client-document-search:<commit-sha>|' .env
docker compose pull
docker compose up -d --no-build
```

Set it back to `:latest` for the next normal deploy.

## Stop after the review

In a session:

```bash
docker compose down        # keeps the database volume
```

Then, from CloudShell:

```bash
aws ec2 stop-instances --region eu-north-1 --instance-ids <instance-id>
```

Rotate the access key, and revoke the OpenAI key if it was made for the
demo. An Elastic IP is billed while the instance is stopped; when the demo
is no longer needed, terminate the instance and release the address
(`aws ec2 release-address --region eu-north-1 --allocation-id <alloc-id>`).
Never run `docker compose down -v` unless you mean to delete the demo data.
