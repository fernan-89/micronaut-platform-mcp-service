# ADR-001: An MCP server that only reads

## Status
Accepted (2026-12-30, the seven decisions approved by the owner).

## Context
The registries of the platform answer one contract for what is broken (platform ADR-001), and lists with filters for the rest. An AI assistant can use all of it through the Model Context Protocol, if somebody gives it tools and a way to sign in. A token of the platform lives ten minutes and is not for a program that stays open for weeks.

## Decision
1. **A service of its own**, `platform-mcp`, on Micronaut and its MCP module, behind the gateway like any other (`/platform-mcp/v1/mcp`). It keeps nothing: no database, no copy of a registry.
2. **An access key per person** (party-authentication ADR-025): it lasts 90 days, its owner can cancel it, and it only reads. The assistant sends it as a bearer token. This service exchanges it for a token of ten minutes at party-authentication and uses that one: **the key goes to no other service**, which is what the protocol asks of a server that calls others. OAuth can come later without changing the tools.
3. **Read only.** The token has the role VIEWER, the registries refuse every write of that role, and this service refuses any other role even if the issuer were to send it.
4. **The company and the role come from the token**, never from an argument of a tool. Each registry checks both again.
5. **It works only with the security of the platform on.** With it off a registry believes any `X-Tenant-Id`, so the endpoint answers 503 instead of data.
6. **The registries are read through the gateway.** An edition that does not start a registry has no route to it (404), so the tool leaves it out; a registry that fails is named in the answer, because "nothing is broken" and "I could not read it" are different things.
7. **What a tool answers is a closed list of fields**, written in a record. A field a registry starts to answer does not reach an assistant until somebody adds it here. No e-mail, secret, internal comment or line of the audit ledger is in any of them. The specifications of an asset, the description of a ticket and the target of a health check are left out too: they are free text, where anybody can have written anything.
8. **Search by text only where a registry has it**: the name and the serial number of an asset, and the words of a published article. The other lists are read by the id of the asset.
9. **Every query is recorded**: who, with which key, which tool, about which asset, and whether it was answered. Never what somebody typed in a search, nor the answer. It goes to the log of this service, and to the compliance ledger in the edition that has one; this service writes there as itself, because the token of the person only reads. A ledger that fails takes nothing from the person: the log still has the query and `mcp.audit.dropped` counts it, as at the gateway (its ADR-023). The gateway does not record these requests.

Also:
- The token of a key is used again for 30 seconds (`MCP_ACCESS_RECHECK_AFTER`), kept by the digest of the key. A cancelled key works at most that long, and the registries refuse its token within 15.
- A request with an `Origin` is refused: it comes from a page in a browser, and the protocol asks the server to check it.
- Which companies have it can depend on the plan (feature `mcp`, `MCP_PLAN_ENABLED`). It is asked here and not at the gateway, because a request with a key names no company until the key is exchanged. Off by default, and open when billing does not answer, as in ADR-026 of the gateway.
- What people typed in the registries reaches the assistant as data. The tools say so in their descriptions, and the worst that a text can do is bounded by the third decision.

## The version of the protocol
The module of Micronaut 5.2 speaks up to 2025-11-25. The version after it (2026-07-28) has no `initialize`: an assistant that prefers it asks first, is refused and goes back to the older one. That was seen with Claude Code 2.1.358, which connects and lists the tools. The tools do not change when the module learns the newer version.

## Consequences
- Positive: one place decides what an assistant can see; no registry changed for it.
- Negative: one question can be eight calls to the gateway, which count in the rate limit of the person.
