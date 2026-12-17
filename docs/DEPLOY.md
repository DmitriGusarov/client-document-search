# Deploy the demo on EC2

Read when: deploying, updating, rolling back or stopping the demo.

Every step here is the human's (CLAUDE.md, "Human-only actions"). The design
is in DECISIONS.md, "Deploy on one EC2 instance with docker-compose" and
"Demo is served over plain HTTP": one t3.small, the app image from GHCR,
Postgres in a container, plain HTTP behind the access key.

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

Run from your own machine with the AWS CLI logged in. It uses the default
VPC. Pick the region you want; `eu-central-2` is Zurich.

```bash
REGION=eu-central-2
MY_IP=$(curl -s https://checkip.amazonaws.com)

aws ec2 create-key-pair --region "$REGION" --key-name search-demo \
  --query KeyMaterial --output text > ~/.ssh/search-demo.pem
chmod 600 ~/.ssh/search-demo.pem

SG=$(aws ec2 create-security-group --region "$REGION" --group-name search-demo \
  --description "client-document-search demo" --query GroupId --output text)
# The app port is open to reviewers; SSH only from your address; 5432 never.
aws ec2 authorize-security-group-ingress --region "$REGION" --group-id "$SG" \
  --protocol tcp --port 8080 --cidr 0.0.0.0/0
aws ec2 authorize-security-group-ingress --region "$REGION" --group-id "$SG" \
  --protocol tcp --port 22 --cidr "$MY_IP/32"

AMI=$(aws ssm get-parameter --region "$REGION" \
  --name /aws/service/canonical/ubuntu/server/24.04/stable/current/amd64/hvm/ebs-gp3/ami-id \
  --query Parameter.Value --output text)
ID=$(aws ec2 run-instances --region "$REGION" --image-id "$AMI" \
  --instance-type t3.small --key-name search-demo --security-group-ids "$SG" \
  --block-device-mappings 'DeviceName=/dev/sda1,Ebs={VolumeSize=20,VolumeType=gp3}' \
  --tag-specifications 'ResourceType=instance,Tags=[{Key=Name,Value=search-demo}]' \
  --query 'Instances[0].InstanceId' --output text)
aws ec2 wait instance-running --region "$REGION" --instance-ids "$ID"
IP=$(aws ec2 describe-instances --region "$REGION" --instance-ids "$ID" \
  --query 'Reservations[0].Instances[0].PublicIpAddress' --output text)
echo "$IP"

# Shows exactly two rules: 8080 from 0.0.0.0/0 and 22 from your address.
aws ec2 describe-security-groups --region "$REGION" --group-ids "$SG" \
  --query 'SecurityGroups[0].IpPermissions[].[FromPort,IpRanges[].CidrIp]'
```

The public IP changes if the instance is stopped and started again.

## Once: prepare the instance

```bash
ssh -i ~/.ssh/search-demo.pem ubuntu@"$IP"
```

On the instance:

```bash
curl -fsSL https://get.docker.com | sudo sh
sudo usermod -aG docker ubuntu
exit
```

Log in again (so the group applies), then:

```bash
git clone https://github.com/DmitriGusarov/client-document-search.git
cd client-document-search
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
into the command line, so it stays out of the shell history. The `demo`
profile refuses to start without the access key or with a placeholder
OpenAI key. Read the access key with `grep APP_SECURITY_ACCESS_KEY .env`
when you need to share it with reviewers; it never goes into the repo.

## Deploy or update

On the instance, in `client-document-search`:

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

Then, from your machine:

```bash
./scripts/e2e.sh http://"$IP":8080 <access-key>
curl -s -o /dev/null -w '%{http_code}\n' -X POST http://"$IP":8080/clients \
  -H 'Content-Type: application/json' -d '{}'   # prints 401
```

## Roll back

Point `APP_IMAGE` in `.env` at an earlier commit's tag, then pull and start:

```bash
sed -i 's|^APP_IMAGE=.*|APP_IMAGE=ghcr.io/dmitrigusarov/client-document-search:<commit-sha>|' .env
docker compose pull
docker compose up -d --no-build
```

Set it back to `:latest` for the next normal deploy.

## Stop after the review

```bash
docker compose down        # keeps the database volume
```

Then stop or terminate the instance in the AWS console, rotate the access
key, and revoke the OpenAI key if it was made for the demo. Never run
`docker compose down -v` unless you mean to delete the demo data.
