package uk.gov.defra.trade.imports.commodities;

public enum CommodityKind {
  NON_GERMINAL,
  GERMINAL;

  boolean lists(boolean codeIsGerminal) {
    return codeIsGerminal == (this == GERMINAL);
  }
}
