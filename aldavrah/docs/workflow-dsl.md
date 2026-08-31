# Workflow DSL

The DSL root kind is `AgenticWorkflow`.

Generic workflows define `spec.pattern: workflow`, `nodes`, and `edges`. Pattern workflows define the same root envelope and place pattern-specific settings in `spec.patternConfig`.

JSON Schema validation must run before compilation, followed by semantic validation with `WorkflowValidator`.
