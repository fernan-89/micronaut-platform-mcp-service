# ThinkLab Platform MCP Service

Lets an AI assistant ask the registries of ThinkLab, for reading only, through the [Model Context Protocol](https://modelcontextprotocol.io). Why it is the way it is: [ADR-001](docs/adr/001-an-mcp-server-that-only-reads.md).

## Tools

| Tool | Answers |
|---|---|
| `what_is_broken` | what the registries judge broken now, the oldest first: backups, recovery plans, patches, capacity, cloud resources, vendor contracts, licences, purchase orders. Arguments: `registry` (only one of them) and `limit` (50; at most 200) |
| `search` | assets by name or serial number, and published articles of the knowledge base by their words, up to 20 of each. Argument: `text` |
| `asset_summary` | one asset: its open incidents and problems, health checks, how its promises stand and its addresses. Argument: `assetId` |
| `what_a_failure_affects` | what depends on an asset in the topology, directly or through others, the nearest first, up to 100. Arguments: `assetId` and `maxHops` (5; at most 10) |

## Connecting an assistant

1. Create an access key in ThinkLab (`POST /party-authentication/v1/access-key/initiate`). It is shown once, lasts 90 days and only reads.
2. Tell the assistant the address and the key. In Claude Code:

```bash
claude mcp add --transport http thinklab https://<gateway>/platform-mcp/v1/mcp --header "Authorization: Bearer <key>"
```

Whoever only opens tickets (REQUESTER) has no key.

## What is recorded

Whose key it was, which tool, the id of the asset when it is about one, and whether it was answered. Never the text of a search or what the answer said.

## Answers other than the protocol's

| Status | Code | When |
|---|---|---|
| 401 | `ERR-MCP-00401` | the key is missing, unknown, expired or cancelled |
| 403 | `ERR-MCP-00403` | the request comes from a page in a browser |
| 403 | `ERR-PLAN-00403` | the plan of the company does not include AI assistants |
| 503 | `ERR-MCP-00503` | the security of the platform is off: this service answers nobody |
| 503 | `ERR-DEPENDENCY-00503` | the sign-in service does not answer |

## Configuration

| Variable | Default | |
|---|---|---|
| `THINKLAB_SECURITY_ENABLED` | `false` | has to be `true` |
| `MCP_GATEWAY_URL` | `http://localhost:8088` | where the registries are read |
| `MCP_PARTY_AUTHENTICATION_URL` | `http://localhost:8082` | where a key is exchanged; the gateway lets nobody reach that route |
| `THINKLAB_JWKS_URL`, `THINKLAB_REVOCATION_URL` | the same service | to verify the tokens |
| `MCP_ACCESS_RECHECK_AFTER` | `30s` | how long a cancelled key can still work |
| `MCP_AUDIT_ENABLED`, `MCP_AUDIT_LEDGER_URL` | `false`, `http://localhost:8094` | records each query on the compliance ledger too; the log has it always |
| `THINKLAB_CLIENT_SECRET` | | the secret this service shows to write on the ledger |
| `MCP_PLAN_ENABLED` | `false` | turns away a company whose plan does not include the feature `mcp`; billing that does not answer lets it through |
| `MICRONAUT_SERVER_PORT` | `8116` | |

## Building

`./gradlew check` runs the tests and the coverage gate. The build and the kit are the ones of every service (`micronaut-thinklab-service-kit`, from GitHub Packages).
