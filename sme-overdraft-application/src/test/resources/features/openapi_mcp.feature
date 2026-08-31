@mcp
Feature: SME overdraft OpenAPI MCP server

  Scenario: List generated MCP tools for overdraft API
    Given the overdraft OpenAPI document is available at "http://localhost:8085/v3/api-docs"
    When the MCP client lists tools from the stateless endpoint
    Then the MCP tool list contains:
      | toolName               |
      | login                  |
      | getapplication         |
      | provideudyam           |
      | providepersonaldetails |
      | uploadbankstatement    |
      | completedocuments      |
