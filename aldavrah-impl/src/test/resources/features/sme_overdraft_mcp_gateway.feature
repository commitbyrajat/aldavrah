Feature: SME overdraft MCP server through AgentGateway

  Scenario: List SME overdraft MCP tools exposed by AgentGateway
    Given the SME overdraft MCP server is registered on AgentGateway
    When I list MCP tools through AgentGateway
    Then AgentGateway exposes the SME overdraft MCP tools
