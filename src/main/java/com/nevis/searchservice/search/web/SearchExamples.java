package com.nevis.searchservice.search.web;

/**
 * Real /search responses from the seeded demo data (scripts/seed.sh), shown in Swagger UI. The
 * investment review's snippet is cut after its first paragraph.
 */
final class SearchExamples {

  static final String NEVIS_WEALTH =
      """
      [
        {
          "type": "client",
          "id": "a76e1a3d-803a-4056-8d89-df30ab361048",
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
          "id": "e7afc501-775c-41db-a082-ee5c701693cf",
          "client_id": "a76e1a3d-803a-4056-8d89-df30ab361048",
          "title": "Investment review Q3",
          "document_type": "investment review",
          "summary": "Quarterly review of the Keller family portfolio for the third quarter, covering performance, asset allocation, risk, income, costs, and outlook. It records agreed actions to rebalance equities, extend Swiss bond duration, review a pillar 3a contribution, and discuss estate planning.",
          "created_at": "2026-12-18T14:53:37.835422Z",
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
          "id": "fca83211-8acb-4d06-aafc-77192ed0d719",
          "client_id": "b14c1876-d464-4973-a9c2-42e755c398e7",
          "title": "Electricity bill March",
          "document_type": "electricity bill",
          "summary": "An ewz electricity bill addressed to Marco Bianchi for service at Seefeldstrasse 42, covering 1–31 March. It shows consumption of 212 kWh and CHF 68.40 due by 30 April.",
          "created_at": "2026-12-18T14:53:39.887184Z",
          "snippet": "ewz Elektrizitaetswerk der Stadt Zuerich\\nCustomer: Marco Bianchi, Seefeldstrasse 42, 8008 Zuerich\\nCustomer number 4471-2209\\nBilling period: 1 March to 31 March\\nConsumption: 212 kWh\\nAmount due: CHF 68.40, payable by 30 April.\\nThank you for paying on time.",
          "matched_by": [
            "semantic",
            "keyword"
          ]
        },
        {
          "type": "document",
          "id": "81ec7db9-0f3c-437d-a0bb-0d9415f6d063",
          "client_id": "b14c1876-d464-4973-a9c2-42e755c398e7",
          "title": "Bank statement April",
          "document_type": "bank statement",
          "summary": "An April account statement from Zurich Cantonal Bank for Marco Bianchi. It shows a salary deposit, rent, a payment to Studio Rossi, a health insurance premium, and opening and closing balances.",
          "created_at": "2026-12-18T14:53:43.550454Z",
          "snippet": "Zurich Cantonal Bank - Account statement April\\nAccount holder: Marco Bianchi\\nIBAN: CH93 0070 0110 0012 3456 7\\nOpening balance: CHF 12,430.15\\n3 April  Salary Alpine Robotics AG  +9,850.00\\n8 April  Rent Seefeldstrasse 42  -2,400.00\\n15 April  Payment to Studio Rossi, invoice INV-2024-0117  -1,280.00\\n22 April  Health insurance premium  -412.30\\nClosing balance: CHF 18,187.85",
          "matched_by": [
            "semantic"
          ]
        }
      ]\
      """;

  private SearchExamples() {}
}
