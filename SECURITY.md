# Security Policy

## Supported Versions

| Version | Supported |
| ------- | --------- |
| v1.11.0 | :white_check_mark: |
| v1.10.0 | :white_check_mark: |
| v1.9.0 | :white_check_mark: |
| < v1.9.0 | :x: |

## Authentication

- **JWT Tokens:** Access tokens (30-day validity) + refresh tokens (7-day validity) using HMAC-SHA256 signing
- **Biometric Auth:** Optional fingerprint authentication via AndroidX BiometricPrompt
- **Password Storage:** Passwords are stored in Supabase remote DB and Room local DB

## Known Security Considerations

- JWT signing secret is embedded in source code (`JwtManager.kt`)
- Supabase anon key is embedded in source code (`SupabaseClient.kt`)
- Supabase Row Level Security (RLS) policies are set to "Allow all access" for demo purposes
- Network security config enforces HTTPS-only for API communication

## Reporting a Vulnerability

If you discover a security vulnerability, please report it by opening an issue on the GitHub repository. Do not disclose security issues publicly.
