package uk.gov.defra.trade.imports.commodities;

import static uk.gov.defra.trade.imports.client.MdmProductSearchResult.ResultType.COMMODITY;
import static uk.gov.defra.trade.imports.client.MdmProductSearchResult.ResultType.SPECIES;

import io.micrometer.core.annotation.Timed;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import uk.gov.defra.trade.imports.client.MdmCommodity;
import uk.gov.defra.trade.imports.client.MdmProductPage;
import uk.gov.defra.trade.imports.client.MdmProductSearchResult;
import uk.gov.defra.trade.imports.client.MdmService;
import uk.gov.defra.trade.imports.logging.LogFields;
import uk.gov.defra.trade.imports.logging.NamedValuesText;

@Slf4j
@Service
@AllArgsConstructor
public class CommoditySearchService {

  static final int MINIMUM_SEARCH_LENGTH = 2;
  static final int MAXIMUM_PAGE_SIZE = 100;

  private final MdmService mdmService;

  @Timed("service.searchCommodities.time")
  public CommoditySearchResponse search(CommodityKind kind, String searchTerm, int page,
      int size) {
    String trimmedSearchTerm = searchTerm == null ? "" : searchTerm.trim();
    if (trimmedSearchTerm.length() < MINIMUM_SEARCH_LENGTH) {
      LogFields.withTenantMessage(
              log.atInfo(),
              NamedValuesText.of(
                  "searchTermLength", trimmedSearchTerm.length(),
                  "minimumSearchLength", MINIMUM_SEARCH_LENGTH))
          .log("Commodity search term is too short, so MDM is not asked");
      return CommoditySearchResponse.builder()
          .total(0).page(page).size(size).groups(List.of()).build();
    }

    MdmProductPage<MdmProductSearchResult> productPage =
        mdmService.searchProducts(trimmedSearchTerm, page, size);
    Set<String> codesLeftOut = codesLeftOutOf(kind, productPage.content());
    if (!codesLeftOut.isEmpty()) {
      LogFields.withTenantMessage(
              log.atInfo(),
              NamedValuesText.of(
                  "searchTerm", trimmedSearchTerm,
                  "codesLeftOut", codesLeftOut,
                  "kind", kind))
          .log("Commodity search leaves out codes of another kind");
    }
    List<SpeciesMatch> candidates = speciesMatchesIn(productPage.content(), codesLeftOut);
    List<SpeciesMatch> matches = namedAndDistinct(candidates);
    List<SpeciesMatch> listed = matches.stream().limit(size).toList();
    logWhatIsLeftOut(trimmedSearchTerm, productPage.content(), candidates,
        matches.size() - listed.size());

    return CommoditySearchResponse.builder()
        .total(matches.size())
        .page(page)
        .size(size)
        .groups(groupsOf(listed))
        .build();
  }

  private static void logWhatIsLeftOut(String searchTerm, List<MdmProductSearchResult> rows,
      List<SpeciesMatch> candidates, int speciesBeyondPageSize) {
    long rowsWithNoCode = rows.stream().filter(row -> codeOf(row) == null).count();
    long speciesWithNoLatinName =
        candidates.stream().filter(match -> match.latinName() == null).count();
    if (rowsWithNoCode == 0 && speciesWithNoLatinName == 0 && speciesBeyondPageSize == 0) {
      return;
    }
    LogFields.withTenantMessage(
            log.atInfo(),
            NamedValuesText.of(
                "searchTerm", searchTerm,
                "rowsWithNoCode", rowsWithNoCode,
                "speciesWithNoLatinName", speciesWithNoLatinName,
                "speciesBeyondPageSize", speciesBeyondPageSize))
        .log("Commodity search leaves out MDM rows and species");
  }

  private Set<String> codesLeftOutOf(CommodityKind kind, List<MdmProductSearchResult> rows) {
    Set<String> codes = rows.stream()
        .map(CommoditySearchService::codeOf)
        .filter(Objects::nonNull)
        .collect(Collectors.toCollection(LinkedHashSet::new));
    Set<String> germinalCodes = mdmService.getCommodities(codes).stream()
        .filter(CommoditySearchService::isGerminal)
        .map(MdmCommodity::code)
        .collect(Collectors.toSet());
    return codes.stream()
        .filter(code -> !kind.lists(germinalCodes.contains(code)))
        .collect(Collectors.toCollection(LinkedHashSet::new));
  }

  private static boolean isGerminal(MdmCommodity commodity) {
    return Boolean.TRUE.equals(commodity.isGerminal());
  }

  private static String codeOf(MdmProductSearchResult row) {
    if (row.resultType() == SPECIES) {
      return row.commodityCnCode();
    }
    if (row.resultType() == COMMODITY) {
      return row.code();
    }
    return null;
  }

  private static List<SpeciesMatch> speciesMatchesIn(List<MdmProductSearchResult> rows,
      Set<String> codesLeftOut) {
    return rows.stream()
        .filter(row -> !codesLeftOut.contains(codeOf(row)))
        .flatMap(CommoditySearchService::speciesMatchesOf)
        .toList();
  }

  private static List<SpeciesMatch> namedAndDistinct(List<SpeciesMatch> candidates) {
    Map<List<String>, SpeciesMatch> matchesByCodeAndLatinName = new LinkedHashMap<>();
    candidates.stream()
        .filter(match -> match.latinName() != null)
        .forEach(match -> matchesByCodeAndLatinName.putIfAbsent(
            List.of(match.code(), match.latinName()), match));
    return List.copyOf(matchesByCodeAndLatinName.values());
  }

  private static Stream<SpeciesMatch> speciesMatchesOf(MdmProductSearchResult row) {
    String code = codeOf(row);
    if (code == null) {
      return Stream.empty();
    }
    return switch (row.resultType()) {
      case SPECIES -> speciesMatchOnSpeciesRow(code, row);
      case COMMODITY -> speciesMatchesOnCommodityRow(code, row);
    };
  }

  private static Stream<SpeciesMatch> speciesMatchOnSpeciesRow(String code,
      MdmProductSearchResult row) {
    return Stream.of(new SpeciesMatch(code, row.latinName(), row.commonName()));
  }

  private static Stream<SpeciesMatch> speciesMatchesOnCommodityRow(String code,
      MdmProductSearchResult row) {
    if (row.species() == null) {
      return Stream.empty();
    }
    return row.species().stream()
        .map(species -> new SpeciesMatch(code, species.latinName(), species.commonName()));
  }

  private static List<CommodityGroup> groupsOf(List<SpeciesMatch> matches) {
    return matches.stream()
        .collect(Collectors.groupingBy(SpeciesMatch::code, LinkedHashMap::new,
            Collectors.mapping(SpeciesMatch::species, Collectors.toList())))
        .entrySet().stream()
        .map(entry -> CommodityGroup.builder().code(entry.getKey()).species(entry.getValue()).build())
        .toList();
  }

  private record SpeciesMatch(String code, String latinName, String commonName) {

    private CommoditySpecies species() {
      return CommoditySpecies.builder().latinName(latinName).commonName(commonName).build();
    }
  }
}
