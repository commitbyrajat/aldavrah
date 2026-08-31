Feature: SME overdraft BDI agent memory

  Scenario: SME overdraft advisor reuses Postgres memory across BDI workflow turns
    Given the SME overdraft advisor declares Postgres memory
    And the Aldavrah agent memory database is ready
    And SME overdraft journey knowledge is available for the memory workflow
    When the SME overdraft BDI workflow runs twice with the same memory id
    Then the second BDI prompt includes the first turn from agent memory
    And the SME overdraft advisor memory is persisted in Postgres

  Scenario: SME overdraft advisor answers a follow-up question through GraphQL using agent memory
    Given the SME overdraft advisor declares Postgres memory
    And the Aldavrah agent memory database is ready
    And SME overdraft journey knowledge is available for the memory workflow
    And the enquer GraphQL endpoint is running with an agent database
    When I ask an initial question and then a follow-up through GraphQL using the same agent id
    Then the follow-up answer uses the remembered SME overdraft constraints
    And the SME overdraft advisor memory is persisted in Postgres
