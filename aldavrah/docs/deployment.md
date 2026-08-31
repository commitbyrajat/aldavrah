# Deployment

Production deployments should include Kubernetes resources for the application, Gateway API routes, agentgateway connectivity, service accounts, secret references, probes, NetworkPolicies, PodDisruptionBudgets, and autoscaling.

Production PostgreSQL is referenced as external infrastructure unless explicitly requested otherwise.
