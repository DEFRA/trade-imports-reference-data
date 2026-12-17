package uk.gov.defra.trade.imports.commodities;

/** Which commodities a search lists, by whether MDM flags their code as germinal. */
public enum CommodityKind {
  LIVE_ANIMALS(false),
  GERMINAL(true);

  private final boolean listsGerminalCodes;

  CommodityKind(boolean listsGerminalCodes) {
    this.listsGerminalCodes = listsGerminalCodes;
  }

  boolean lists(boolean codeIsGerminal) {
    return codeIsGerminal == listsGerminalCodes;
  }
}
