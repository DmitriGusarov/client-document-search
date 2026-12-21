package com.nevis.searchservice.search.web;

/**
 * Real /search responses from one run, shown in Swagger UI: scripts/seed.sh, then the README's
 * client and document. The investment review's snippet is cut after its first paragraph.
 */
final class SearchExamples {

  static final String NEVIS_WEALTH =
      """
      [
        {
          "type": "client",
          "id": "44a55837-ebb9-4997-ba0f-a9179b7a57c9",
          "first_name": "John",
          "last_name": "Doe",
          "email": "john.doe@neviswealth.com",
          "description": "Prefers calls in the morning.",
          "social_links": [
            "https://www.linkedin.com/in/john-doe"
          ],
          "matched_fields": [
            "email"
          ]
        },
        {
          "type": "client",
          "id": "3cbbaf0d-9915-4118-830a-8f017fef4287",
          "first_name": "Lena",
          "last_name": "Keller",
          "email": "lena.keller@neviswealth.com",
          "description": "Long-standing private client; balanced mandate, family office relationship.",
          "social_links": [
            "https://www.linkedin.com/in/lena-keller-example"
          ],
          "matched_fields": [
            "email"
          ]
        },
        {
          "type": "document",
          "id": "a7e5dfea-f640-4f8f-b798-23a99e8e0147",
          "client_id": "3cbbaf0d-9915-4118-830a-8f017fef4287",
          "title": "Investment review Q3",
          "document_type": "investment review",
          "summary": "A quarterly review of the Keller family portfolio covering Q3 performance, asset allocation, risk, income, costs, and the investment outlook. It records agreed actions to rebalance equities, adjust bond duration, review a pillar 3a contribution, and schedule an estate planning conversation.",
          "created_at": "2026-12-21T16:05:53.597367Z",
          "snippet": "Quarterly investment review for the Keller family portfolio, third quarter. This review covers performance, allocation, risk and the actions agreed with the client during the meeting held at the NevisWealth office in Zurich. …",
          "matched_by": [
            "semantic",
            "keyword"
          ]
        }
      ]\
      """;

  static final String ADDRESS_PROOF =
      """
      [
        {
          "type": "document",
          "id": "8ea3e9cd-9a4c-46a5-9fac-f29cce27ad1d",
          "client_id": "44a55837-ebb9-4997-ba0f-a9179b7a57c9",
          "title": "Utility bill",
          "document_type": "utility bill",
          "summary": "A Stadtwerke Muenchen bill for gas and electricity for February, addressed to John Doe at Leopoldstrasse 12, Muenchen. It shows an amount due of EUR 94.20.",
          "created_at": "2026-12-21T16:06:19.98374Z",
          "snippet": "Stadtwerke Muenchen. Customer: John Doe, Leopoldstrasse 12, 80802 Muenchen. Gas and electricity for February. Amount due: EUR 94.20.",
          "matched_by": [
            "semantic",
            "keyword"
          ]
        },
        {
          "type": "document",
          "id": "aa9e42d0-9e49-4780-8e91-f3faec27ebd5",
          "client_id": "cb3808fa-f75c-4785-8892-b756108a44d6",
          "title": "Electricity bill March",
          "document_type": "electricity bill",
          "summary": "An ewz electricity bill for Marco Bianchi covering 1 March to 31 March. It records consumption of 212 kWh and an amount due of CHF 68.40 by 30 April.",
          "created_at": "2026-12-21T16:05:55.920447Z",
          "snippet": "ewz Elektrizitaetswerk der Stadt Zuerich\\nCustomer: Marco Bianchi, Seefeldstrasse 42, 8008 Zuerich\\nCustomer number 4471-2209\\nBilling period: 1 March to 31 March\\nConsumption: 212 kWh\\nAmount due: CHF 68.40, payable by 30 April.\\nThank you for paying on time.",
          "matched_by": [
            "semantic",
            "keyword"
          ]
        },
        {
          "type": "document",
          "id": "ebb9341d-3bbd-4bbb-ab76-580333e66375",
          "client_id": "cb3808fa-f75c-4785-8892-b756108a44d6",
          "title": "Utility bill Q1",
          "document_type": "utility bill",
          "summary": "A first-quarter EKZ bill for water, gas, and waste collection for Marco Bianchi at Seefeldstrasse 42, Zürich. It lists charges totaling CHF 214.75, payable by 31 May.",
          "created_at": "2026-12-21T16:05:59.525535Z",
          "snippet": "Utility bill, first quarter\\nEKZ Elektrizitaetswerke des Kantons Zuerich\\nCustomer: Marco Bianchi, Seefeldstrasse 42, 8008 Zuerich\\nCustomer number 9027-1185\\nThis utility bill covers water, gas and waste collection from 1 January to 31 March.\\nWater: CHF 96.30\\nGas: CHF 88.15\\nWaste collection: CHF 30.30\\nAmount due: CHF 214.75, payable by 31 May.",
          "matched_by": [
            "semantic",
            "keyword"
          ]
        },
        {
          "type": "document",
          "id": "ca8b501f-64d4-447a-a31c-3cc1d9f621c5",
          "client_id": "cb3808fa-f75c-4785-8892-b756108a44d6",
          "title": "Bank statement April",
          "document_type": "bank statement",
          "summary": "April account statement from Zurich Cantonal Bank for Marco Bianchi. It shows a salary deposit and payments for rent, an invoice, and health insurance, with a closing balance of CHF 18,187.85.",
          "created_at": "2026-12-21T16:06:03.540464Z",
          "snippet": "Zurich Cantonal Bank - Account statement April\\nAccount holder: Marco Bianchi\\nIBAN: CH93 0070 0110 0012 3456 7\\nOpening balance: CHF 12,430.15\\n3 April  Salary Alpine Robotics AG  +9,850.00\\n8 April  Rent Seefeldstrasse 42  -2,400.00\\n15 April  Payment to Studio Rossi, invoice INV-2024-0117  -1,280.00\\n22 April  Health insurance premium  -412.30\\nClosing balance: CHF 18,187.85",
          "matched_by": [
            "semantic"
          ]
        },
        {
          "type": "document",
          "id": "1466d454-aacc-4438-af18-ca7e0306f60f",
          "client_id": "cb3808fa-f75c-4785-8892-b756108a44d6",
          "title": "Passport scan",
          "document_type": "passport",
          "summary": "An Italian passport issued to Marco Bianchi by the Questura di Milano. It shows his identity details, nationality, date of birth, and passport issue and expiry dates.",
          "created_at": "2026-12-21T16:06:01.55157Z",
          "snippet": "Repubblica Italiana - Passaporto / Passport\\nSurname: Bianchi\\nGiven names: Marco\\nNationality: Italiana\\nDate of birth: 14 June 1986\\nPlace of birth: Milano\\nPassport number: YA1234567\\nDate of issue: 2 February 2021\\nDate of expiry: 1 February 2031\\nIssuing authority: Questura di Milano",
          "matched_by": [
            "semantic"
          ]
        }
      ]\
      """;

  private SearchExamples() {}
}
