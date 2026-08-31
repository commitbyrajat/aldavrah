Feature: Agent YAML publication through GraphQL

  Scenario: Publish blackboard agent YAML
    Given the enquer GraphQL endpoint is running with an agent database
    When I publish the "workflows/sme-overdraft-blackboard.yaml" YAML to the GraphQL endpoint
    Then GraphQL returns an agent id for "sme-overdraft-blackboard" with pattern "blackboard"
    And the published agent YAML is saved in the agent database
    And the published agent is executed by the processor

  Scenario: Publish debate agent YAML
    Given the enquer GraphQL endpoint is running with an agent database
    When I publish the "workflows/sme-overdraft-debate.yaml" YAML to the GraphQL endpoint
    Then GraphQL returns an agent id for "sme-overdraft-debate" with pattern "debate"
    And the published agent YAML is saved in the agent database
    And the published agent is executed by the processor

  Scenario: Publish GOAP agent YAML
    Given the enquer GraphQL endpoint is running with an agent database
    When I publish the "workflows/sme-overdraft-goap.yaml" YAML to the GraphQL endpoint
    Then GraphQL returns an agent id for "sme-overdraft-goap" with pattern "goap"
    And the published agent YAML is saved in the agent database
    And the published agent is executed by the processor

  Scenario: Publish P2P agent YAML
    Given the enquer GraphQL endpoint is running with an agent database
    When I publish the "workflows/sme-overdraft-p2p.yaml" YAML to the GraphQL endpoint
    Then GraphQL returns an agent id for "sme-overdraft-p2p" with pattern "p2p"
    And the published agent YAML is saved in the agent database
    And the published agent is executed by the processor

  Scenario: Publish voting agent YAML
    Given the enquer GraphQL endpoint is running with an agent database
    When I publish the "workflows/sme-overdraft-voting.yaml" YAML to the GraphQL endpoint
    Then GraphQL returns an agent id for "sme-overdraft-voting" with pattern "voting"
    And the published agent YAML is saved in the agent database
    And the published agent is executed by the processor
