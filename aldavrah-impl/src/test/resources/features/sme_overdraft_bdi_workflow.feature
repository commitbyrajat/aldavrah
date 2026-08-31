Feature: SME overdraft BDI agentic workflow

  Scenario: Run the SME overdraft advisor workflow with durable jobs, RAG, and telemetry
    Given LLM endpoint and API key are configured
    Given the aldavrah infrastructure is running
    And JobRunr is initialized with Postgres
    And SME overdraft journey knowledge is indexed in Qdrant
    When the SME overdraft BDI workflow runs for an application intake
    Then the workflow should recommend the next overdraft application action
    And a JobRunr job should be persisted in Postgres
    And workflow telemetry should be visible in Grafana

  Scenario: Validate and execute the SME overdraft BDI workflow resource
    Given LLM endpoint and API key are configured
    Given the SME overdraft BDI workflow resource is loaded
    Then the workflow resource should describe a BDI workflow named "sme-overdraft-bdi"
    And the workflow resource should reference existing advisor and SME journey resources
    And the workflow resource should select the top 3 desires by priority
    Given the aldavrah infrastructure is running
    And JobRunr is initialized with Postgres
    And SME overdraft journey knowledge is indexed in Qdrant
    When the SME overdraft BDI workflow resource runs for an application intake
    Then the workflow should recommend the next overdraft application action
    And a JobRunr job should be persisted in Postgres
    And workflow telemetry should be visible in Grafana

  Scenario: Execute the SME overdraft BDI workflow through GraphQL with Qdrant RAG
    Given LLM endpoint and API key are configured
    Given the GraphQL endpoint and processor are running for BDI workflow execution
    And Qdrant contains the SME overdraft journey collection
    When I enqueue the SME overdraft BDI workflow through GraphQL
    Then GraphQL returns a BDI workflow request id
    And the BDI workflow request eventually completes through GraphQL polling
    And Qdrant should contain newly indexed SME overdraft knowledge for the BDI request
