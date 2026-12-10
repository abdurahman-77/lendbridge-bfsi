# ADR-0006: CI/CD — GitHub Actions for PR checks, Jenkins for release, Cloudflare Pages for docs

**Status:** Accepted

## Context
Many banks run Jenkins on-prem for controlled releases, while open-source contributors expect GitHub
checks on pull requests.

## Decision
- **GitHub Actions** (`.github/workflows/ci.yml`): build, test, coverage on every PR and push.
- **Jenkins** (`Jenkinsfile`): build → test → dependency scan → image → staging → manual approval → prod.
- **Cloudflare Pages** (`.github/workflows/pages.yml`): deploys the static `site/` documentation.

## Consequences
+ Fast developer feedback and an auditable, gated release path.
- Two pipeline definitions to maintain; kept minimal and sharing the same Maven commands.
