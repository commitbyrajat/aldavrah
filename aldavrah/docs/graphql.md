# GraphQL

GraphQL is the application-facing API for invoking agents, RAG, workflows, querying executions, handling subscriptions, cancellation, and human tasks.

GraphQL resolvers must delegate to `InvocationService` and must not execute workflow nodes directly.
