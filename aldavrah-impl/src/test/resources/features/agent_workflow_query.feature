Feature: Agent workflow query execution through GraphQL

  Scenario: List active workflows and execute an agent query by thread
    Given the GraphQL endpoint and processor are running with active agentic workflows
    When I list active agentic workflows through GraphQL
    Then GraphQL lists active workflows with agent ids for blackboard, debate, goap, p2p, and voting
    When I submit the query "Which SME overdraft application step should run next when Udyam is captured but one bank statement is pending?" for the "sme-overdraft-voting" workflow
    Then GraphQL returns a thread id for the submitted query
    And polling the thread eventually returns the generated response
