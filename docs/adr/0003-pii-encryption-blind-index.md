# ADR-0003: Field-level AES-256-GCM encryption with HMAC blind index

**Status:** Accepted

## Context
PDPA (No. 9 of 2022) and the bank's data protection standards require PII protection at rest. Disk/TDE
encryption alone does not protect against database-level access by operators or SQL injection.

## Decision
- Encrypt PII columns in the application with AES-256-GCM via a JPA `AttributeConverter`.
- Format: `<keyId>:<base64 iv>:<base64 ciphertext+tag>`, random 96-bit IV per value.
- For duplicate detection, store `nic_hash = HMAC-SHA256(indexKey, normalisedNic)`.
- Keys are injected from the environment (KMS / Vault in production), never committed.

## Consequences
+ A DB dump reveals no PII; key ID enables rotation.
- No `LIKE` search on encrypted fields (acceptable — only exact NIC lookup is needed).
