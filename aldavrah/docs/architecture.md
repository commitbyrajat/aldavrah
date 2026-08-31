# Architecture

The platform separates protocol adapters, workflow orchestration, durable execution, AI runtime integrations, and observability.

`orchestrator-model` is framework-free. `orchestrator-core` owns SPIs and workflow contracts. Runtime modules compose implementations. GraphQL and A2A are adapters over `InvocationService`.

Durable workflow state belongs in PostgreSQL application tables, not in JobRunr tables or local JVM memory.
