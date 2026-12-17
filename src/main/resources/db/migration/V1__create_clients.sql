CREATE TABLE clients (
  id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  first_name   text NOT NULL,
  last_name    text NOT NULL,
  email        text NOT NULL,
  description  text,
  social_links text[] NOT NULL DEFAULT '{}'
);

-- Email is stored as given; uniqueness ignores letter case.
CREATE UNIQUE INDEX clients_email_lower_uq ON clients (lower(email));
