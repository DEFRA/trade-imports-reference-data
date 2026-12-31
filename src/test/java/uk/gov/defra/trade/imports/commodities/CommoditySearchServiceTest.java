package uk.gov.defra.trade.imports.commodities;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static uk.gov.defra.trade.imports.testsupport.CapturedLogs.loggedBy;
import static uk.gov.defra.trade.imports.testsupport.CapturedLogs.loggedLinesOf;

import ch.qos.logback.classic.Level;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;
import uk.gov.defra.trade.imports.client.MdmClient;
import uk.gov.defra.trade.imports.client.MdmCommodity;
import uk.gov.defra.trade.imports.client.MdmProductPage;
import uk.gov.defra.trade.imports.client.MdmProductSearchResult;
import uk.gov.defra.trade.imports.client.MdmProductSearchResult.ResultType;
import uk.gov.defra.trade.imports.client.MdmService;
import uk.gov.defra.trade.imports.client.MdmSpecies;
import uk.gov.defra.trade.imports.configuration.MdmConfiguration;
import uk.gov.defra.trade.imports.testsupport.CapturedLogs.LoggedLine;

@ExtendWith(MockitoExtension.class)
class CommoditySearchServiceTest {

  @Mock
  private MdmClient mdmClient;

  private CommoditySearchService service;

  @BeforeEach
  void setUp() {
    service = new CommoditySearchService(new MdmService(mdmClient, new MdmConfiguration()));
  }

  @Test
  void search_groupsSpeciesByCodeInMdmOrder() {
    givenMdmSearchAnswers("dog", 0, 10, page(
        species("01061900", "Nyctereutes procyonoides", "Raccoon Dog"),
        species("01061900", "Canis familiaris", "Dog")));
    givenMdmCommodities(commodity("01061900", false));

    CommoditySearchResponse response = service.search(CommodityKind.NON_GERMINAL, "dog", 0, 10);

    assertThat(response.total()).isEqualTo(2);
    assertThat(response.groups()).containsExactly(CommodityGroup.builder()
        .code("01061900")
        .species(List.of(
            CommoditySpecies.builder().latinName("Nyctereutes procyonoides").commonName("Raccoon Dog")
                .build(),
            CommoditySpecies.builder().latinName("Canis familiaris").commonName("Dog").build()))
        .build());
  }

  @Test
  void search_listsACommodityRowsSpeciesOncePerCode() {
    givenMdmSearchAnswers("horse", 0, 10, page(
        species("0101", "Equus cabalus", "Horse"),
        species("05119985", "Equus cabalus", "Horse"),
        species("05119985", "Equus caballus", "Horse"),
        species("01061900", "Equidae", "Horses"),
        species("01061900", "Equus", "Horses"),
        species("05119985", "Equidae", "Horses"),
        commodityRow("0101",
            MdmSpecies.builder().latinName("Equus cabalus*asinus").build(),
            MdmSpecies.builder().latinName("Equus cabalus").commonName("Horse").build(),
            MdmSpecies.builder().latinName("Equus asinus").commonName("Donkey").build())));
    givenMdmCommodities(commodity("0101", false), commodity("05119985", true),
        commodity("01061900", false));

    CommoditySearchResponse response = service.search(CommodityKind.NON_GERMINAL, "horse", 0, 10);

    assertThat(response.total()).isEqualTo(5);
    assertThat(response.groups()).containsExactly(
        CommodityGroup.builder()
            .code("0101")
            .species(List.of(
                CommoditySpecies.builder().latinName("Equus cabalus").commonName("Horse").build(),
                CommoditySpecies.builder().latinName("Equus cabalus*asinus").build(),
                CommoditySpecies.builder().latinName("Equus asinus").commonName("Donkey").build()))
            .build(),
        CommodityGroup.builder()
            .code("01061900")
            .species(List.of(
                CommoditySpecies.builder().latinName("Equidae").commonName("Horses").build(),
                CommoditySpecies.builder().latinName("Equus").commonName("Horses").build()))
            .build());
  }

  @Test
  void search_leavesOutTheCodesMdmFlagsAsGerminal_forTheNonGerminalKind() {
    givenMdmSearchAnswers("cattle", 0, 10, page(
        species("0102", "Bos taurus", "Cattle or Cow"),
        species("05119985", "Bos taurus", "Cattle or Cow"),
        species("05111000", "Bos taurus", "Cattle or Cow"),
        commodityRow("05111000",
            MdmSpecies.builder().latinName("Bos").commonName("Cattle").build())));
    givenMdmCommodities(commodity("0102", false), commodity("05119985", true),
        commodity("05111000", true));

    CommoditySearchResponse response = service.search(CommodityKind.NON_GERMINAL, "cattle", 0, 10);

    assertThat(response.groups()).containsExactly(CommodityGroup.builder()
        .code("0102")
        .species(List.of(
            CommoditySpecies.builder().latinName("Bos taurus").commonName("Cattle or Cow").build()))
        .build());
  }

  @Test
  void search_listsOnlyTheCodesMdmFlagsAsGerminal_forTheGerminalKind() {
    givenMdmSearchAnswers("cattle", 0, 10, page(
        species("0102", "Bos taurus", "Cattle or Cow"),
        species("05119985", "Bos taurus", "Cattle or Cow"),
        species("05111000", "Bos taurus", "Cattle or Cow"),
        species("05111000", "Bos taurus", "Cattle or Cow"),
        species("05111000", "Bos", null)));
    givenMdmCommodities(commodity("0102", false), commodity("05119985", true),
        commodity("05111000", true));

    CommoditySearchResponse response = service.search(CommodityKind.GERMINAL, "cattle", 0, 10);

    assertThat(response.total()).isEqualTo(3);
    assertThat(response.groups()).containsExactly(
        CommodityGroup.builder().code("05119985")
            .species(List.of(CommoditySpecies.builder().latinName("Bos taurus")
                .commonName("Cattle or Cow").build()))
            .build(),
        CommodityGroup.builder().code("05111000")
            .species(List.of(
                CommoditySpecies.builder().latinName("Bos taurus").commonName("Cattle or Cow")
                    .build(),
                CommoditySpecies.builder().latinName("Bos").build()))
            .build());
  }

  @Test
  void search_listsNoCode_forTheGerminalKind_whenMdmDoesNotFlagItGerminal() {
    givenMdmSearchAnswers("cattle", 0, 10, page(
        species("0102", "Bos taurus", "Cattle or Cow"),
        species("05111000", "Bos taurus", "Cattle or Cow")));
    givenMdmCommodities(commodity("0102", false), commodity("05111000", null));

    CommoditySearchResponse response = service.search(CommodityKind.GERMINAL, "cattle", 0, 10);

    assertThat(response.groups()).isEmpty();
  }

  @Test
  void search_listsACodeOutsideTheLiveAnimalsChapter_whenMdmDoesNotFlagItGerminal() {
    givenMdmSearchAnswers("cattle", 0, 10, page(
        species("0102", "Bos taurus", "Cattle or Cow"),
        species("05111000", "Bos taurus", "Cattle or Cow")));
    givenMdmCommodities(commodity("0102", false), commodity("05111000", null));

    CommoditySearchResponse response = service.search(CommodityKind.NON_GERMINAL, "cattle", 0, 10);

    CommoditySpecies cattle =
        CommoditySpecies.builder().latinName("Bos taurus").commonName("Cattle or Cow").build();
    assertThat(response.groups()).containsExactly(
        CommodityGroup.builder().code("0102").species(List.of(cattle)).build(),
        CommodityGroup.builder().code("05111000").species(List.of(cattle)).build());
  }

  @Test
  void search_countsEverySpeciesMatchButListsNoMoreThanThePageSize() {
    givenMdmSearchAnswers("0102", 0, 2, page(
        commodityRow("0102",
            MdmSpecies.builder().latinName("Bos").commonName("Cattle").build(),
            MdmSpecies.builder().latinName("Bubalus").commonName("water buffalos").build(),
            MdmSpecies.builder().latinName("Bos taurus").commonName("Cattle or Cow").build()),
        species("01061900", "Bos taurus", "Cattle or Cow")));
    givenMdmCommodities(commodity("0102", false), commodity("01061900", false));

    CommoditySearchResponse response = service.search(CommodityKind.NON_GERMINAL, "0102", 0, 2);

    assertThat(response.total()).isEqualTo(4);
    assertThat(response.groups()).containsExactly(CommodityGroup.builder()
        .code("0102")
        .species(List.of(
            CommoditySpecies.builder().latinName("Bos").commonName("Cattle").build(),
            CommoditySpecies.builder().latinName("Bubalus").commonName("water buffalos").build()))
        .build());
  }

  @Test
  void search_listsOnlyTheNamedSpeciesOfRowsWithAKnownResultType() {
    givenMdmSearchAnswers("bos", 0, 10, page(
        MdmProductSearchResult.builder().code("0103").latinName("Sus scrofa").build(),
        commodityRow("0102",
            MdmSpecies.builder().commonName("Cattle").build(),
            MdmSpecies.builder().latinName("Bos").commonName("Cattle").build())));
    givenMdmCommodities(commodity("0102", false));

    CommoditySearchResponse response = service.search(CommodityKind.NON_GERMINAL, "bos", 0, 10);

    assertThat(response.total()).isEqualTo(1);
    assertThat(response.groups()).containsExactly(CommodityGroup.builder()
        .code("0102")
        .species(List.of(CommoditySpecies.builder().latinName("Bos").commonName("Cattle").build()))
        .build());
  }

  @Test
  void search_listsNothingForACommodityRowWithNoSpecies() {
    givenMdmSearchAnswers("bos", 0, 10, page(
        MdmProductSearchResult.builder().resultType(ResultType.COMMODITY).code("0102").build(),
        species("0103", "Sus scrofa", "Pig")));
    givenMdmCommodities(commodity("0102", false), commodity("0103", false));

    CommoditySearchResponse response = service.search(CommodityKind.NON_GERMINAL, "bos", 0, 10);

    assertThat(response.total()).isEqualTo(1);
    assertThat(response.groups()).containsExactly(CommodityGroup.builder()
        .code("0103")
        .species(List.of(CommoditySpecies.builder().latinName("Sus scrofa").commonName("Pig").build()))
        .build());
  }

  @Test
  void search_logsTheRowsAndSpeciesItLeavesOut() {
    givenMdmSearchAnswers("bos", 0, 1, page(
        MdmProductSearchResult.builder().code("0103").latinName("Sus scrofa").build(),
        commodityRow("0102",
            MdmSpecies.builder().commonName("Cattle").build(),
            MdmSpecies.builder().latinName("Bos").build(),
            MdmSpecies.builder().latinName("Bubalus").build())));
    givenMdmCommodities(commodity("0102", false));

    var events = loggedBy(CommoditySearchService.class,
        () -> service.search(CommodityKind.NON_GERMINAL, "bos", 0, 1));

    assertThat(loggedLinesOf(events)).containsExactly(
        new LoggedLine(
            Level.INFO,
            "Commodity search leaves out MDM rows and species",
            Map.of(
                "tenant.message",
                "searchTerm bos, rowsWithNoCode 1, speciesWithNoLatinName 1, "
                    + "speciesBeyondPageSize 1")));
  }

  @Test
  void search_logsTheLengthOfATrimmedTermTooShortToSearch() {
    var events = loggedBy(CommoditySearchService.class,
        () -> service.search(CommodityKind.NON_GERMINAL, " c ", 0, 10));

    assertThat(loggedLinesOf(events)).containsExactly(
        new LoggedLine(
            Level.INFO,
            "Commodity search term is too short, so MDM is not asked",
            Map.of("tenant.message", "searchTermLength 1, minimumSearchLength 2")));
  }

  @Test
  void search_logsTheTrimmedTermAndTheCodesOfAnotherKindItLeavesOut() {
    givenMdmSearchAnswers("cattle", 0, 10, page(
        species("0102", "Bos taurus", "Cattle or Cow"),
        species("05119985", "Bos taurus", "Cattle or Cow")));
    givenMdmCommodities(commodity("0102", false), commodity("05119985", true));

    var events =
        loggedBy(CommoditySearchService.class,
            () -> service.search(CommodityKind.NON_GERMINAL, "  cattle  ", 0, 10));

    assertThat(loggedLinesOf(events)).containsExactly(
        new LoggedLine(
            Level.INFO,
            "Commodity search leaves out codes of another kind",
            Map.of("tenant.message",
                "searchTerm cattle, codesLeftOut 05119985, kind NON_GERMINAL")));
  }

  @Test
  void search_trimsTheTermBeforeSearching() {
    givenMdmSearchAnswers("dog", 0, 10, page(species("01061900", "Canis familiaris", "Dog")));
    givenMdmCommodities(commodity("01061900", false));

    CommoditySearchResponse response = service.search(CommodityKind.NON_GERMINAL, "  dog  ", 0, 10);

    assertThat(response.groups()).containsExactly(CommodityGroup.builder()
        .code("01061900")
        .species(List.of(
            CommoditySpecies.builder().latinName("Canis familiaris").commonName("Dog").build()))
        .build());
  }

  @Test
  void search_returnsNothingWithoutCallingMdm_whenTheTrimmedTermIsShorterThanTheMinimum() {
    CommoditySearchResponse blank = service.search(CommodityKind.NON_GERMINAL, "   ", 0, 10);
    CommoditySearchResponse missing = service.search(CommodityKind.NON_GERMINAL, null, 0, 10);
    String tooShortTerm = "c".repeat(CommoditySearchService.MINIMUM_SEARCH_LENGTH - 1);
    CommoditySearchResponse tooShort =
        service.search(CommodityKind.NON_GERMINAL, " " + tooShortTerm + " ", 0, 10);

    assertThat(List.of(blank, missing, tooShort)).allSatisfy(response -> {
      assertThat(response.total()).isZero();
      assertThat(response.groups()).isEmpty();
    });
    verifyNoInteractions(mdmClient);
  }

  private void givenMdmSearchAnswers(String searchTerm, int page, int size,
      MdmProductPage<MdmProductSearchResult> productPage) {
    when(mdmClient.searchProducts(any(), eq(searchTerm), any(), eq(page), eq(size)))
        .thenReturn(ResponseEntity.ok(productPage));
  }

  private void givenMdmCommodities(MdmCommodity... commodities) {
    when(mdmClient.getCommodities(any(), any(), any()))
        .thenReturn(ResponseEntity.ok(List.of(commodities)));
  }

  private static MdmCommodity commodity(String code, Boolean isGerminal) {
    return MdmCommodity.builder().code(code).isGerminal(isGerminal).build();
  }

  private static MdmProductPage<MdmProductSearchResult> page(MdmProductSearchResult... rows) {
    return MdmProductPage.<MdmProductSearchResult>builder()
        .content(List.of(rows))
        .totalElements((long) rows.length)
        .build();
  }

  private static MdmProductSearchResult species(String code, String latinName, String commonName) {
    return MdmProductSearchResult.builder()
        .resultType(ResultType.SPECIES)
        .commodityCnCode(code)
        .latinName(latinName)
        .commonName(commonName)
        .build();
  }

  private static MdmProductSearchResult commodityRow(String code, MdmSpecies... species) {
    return MdmProductSearchResult.builder()
        .resultType(ResultType.COMMODITY)
        .code(code)
        .species(List.of(species))
        .build();
  }
}
