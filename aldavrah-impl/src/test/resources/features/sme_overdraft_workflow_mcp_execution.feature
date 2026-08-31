Feature: SME overdraft workflow MCP execution

  Scenario: Execute SME overdraft voting workflow with real MCP tool calls
    Given the live enquer GraphQL endpoint is available for SME MCP workflow execution
    When I publish the SME overdraft voting workflow through GraphQL
    And I submit an SME overdraft voting query that requires MCP tool execution
    Then the processor completes the SME overdraft MCP backed workflow
    And the workflow response contains actual MCP tool execution for login and application status
