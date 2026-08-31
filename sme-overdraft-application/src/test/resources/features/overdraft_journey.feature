Feature: SME overdraft facility application

  Scenario: Start and complete a fresh overdraft application
    Given no in-progress overdraft application exists for mobile "9876543210" and PAN "ABCDE1234F"
    When the applicant logs in with mobile "9876543210" and PAN "ABCDE1234F"
    Then a new overdraft application number is issued at "UDYAM_REQUIRED"
    And the API asks the applicant to enter the Udyam number
    When the applicant submits Udyam number "UDYAM-KA-12-1234567"
    Then SME details are fetched for "UDYAM-KA-12-1234567"
    And the application asks for personal details
    When the applicant submits personal details
    Then the application asks for PAN-linked bank account statements
    When the applicant uploads PDF statements for bank accounts
      | accountNumber    |
      | 1111222233334444 |
      | 5555666677778888 |
    And the applicant completes document upload
    Then the same application number is submitted
    And the calculated net worth is "1333200.00"

  Scenario: Locate an in-progress overdraft application by mobile and PAN
    Given an applicant has reached personal details for mobile "9123456780" and PAN "FGHIJ5678K"
    When the applicant logs in with mobile "9123456780" and PAN "FGHIJ5678K"
    Then the existing overdraft application number is returned at "PERSONAL_DETAILS_REQUIRED"
    And the API asks the applicant to continue with personal details

  Scenario: Locate a submitted overdraft application by mobile and PAN
    Given an applicant has submitted an overdraft application for mobile "9012345678" and PAN "KLMNO9012P"
    When the applicant logs in with mobile "9012345678" and PAN "KLMNO9012P"
    Then the submitted overdraft application number is returned for tracking
