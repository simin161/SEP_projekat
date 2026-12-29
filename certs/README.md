# Certificates

`generate.sh` creates the team certificate authority (CA) and one certificate per service. It needs OpenSSL 3; on Windows run it in Git Bash.

```
export SSL_KEY_STORE_PASSWORD=<password for the .p12 files>
bash certs/generate.sh 192.168.1.10 192.168.1.11
```

The arguments are the IP addresses of the computers in the demo. Without arguments the certificates are valid only for the service name, `localhost` and `127.0.0.1`.

Everything is written to `certs/out/`, which is not in git:

| File | Use |
|---|---|
| `ca.crt` | Give it to every service, browser and phone that must trust the team |
| `ca.key` | Signs new certificates. Keep it on one computer only |
| `<service>.p12` | Certificate and key for a Spring service (`SSL_KEY_STORE=file:<path>`) |
| `<service>.crt`, `<service>.key` | The same in PEM format, for nginx |
| `inventory.csv` | List of all certificates with their expiry date, fingerprint and addresses (PCI DSS 4.2.1.1) |

A service certificate is valid for 90 days, the CA for one year. Running the script again replaces the service certificates and keeps the CA. For two computers run it once and copy the needed files to the other one: two runs on two computers create two CAs that do not trust each other.
