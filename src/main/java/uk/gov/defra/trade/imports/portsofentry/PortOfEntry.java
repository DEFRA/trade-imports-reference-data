package uk.gov.defra.trade.imports.portsofentry;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import uk.gov.defra.trade.imports.client.MdmPortOfEntry;
import uk.gov.defra.trade.imports.logging.LogFields;
import uk.gov.defra.trade.imports.logging.NamedValuesText;

@Slf4j
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PortOfEntry {

  private static final Set<String> REPORTED_UNKNOWN_TRAFFIC_BY_PORT = ConcurrentHashMap.newKeySet();

  private String code;
  private String name;
  private PortType type;

  public PortOfEntry(MdmPortOfEntry mdm) {
    this.code = mdm.getCode();
    this.name = mdm.getName();
    this.type = PortType.fromTraffic(mdm.getTraffic()).orElse(null);
    if (type == null && REPORTED_UNKNOWN_TRAFFIC_BY_PORT.add(code + "|" + mdm.getTraffic())) {
      log.atWarn()
          .addKeyValue(
              LogFields.TENANT_MESSAGE,
              NamedValuesText.of("portCode", code, "traffic", mdm.getTraffic()))
          .log("MDM port has traffic that is not a known port type, so it is listed last with no type");
    }
  }
}
