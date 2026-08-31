Feature: SME overdraft workflow execution through GraphQL

  Scenario: Validate, schedule, and execute every updated SME overdraft workflow
    Given the live enquer GraphQL endpoint is available for SME workflow execution
    When I publish all updated SME overdraft workflow YAMLs through GraphQL
    Then GraphQL validates and activates every SME overdraft workflow
    When I submit an execution query for each validated SME overdraft workflow
    Then enquer creates JobRunr jobs for every validated SME overdraft workflow
    And the processor completes every scheduled SME overdraft workflow
    And each completed SME overdraft workflow stores a thread response
