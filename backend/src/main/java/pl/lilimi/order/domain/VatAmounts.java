package pl.lilimi.order.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/** Gross-inclusive calculation; rounding is per document line, in grosz. */
public record VatAmounts(int rate, long gross, long net, long vat) {
  public static VatAmounts of(long gross, int rate) {
    if (gross < 0 || rate < 0 || rate > 100) throw new IllegalArgumentException("Invalid tax amounts");
    long net = BigDecimal.valueOf(gross).multiply(BigDecimal.valueOf(100))
        .divide(BigDecimal.valueOf(100L + rate), 0, RoundingMode.HALF_UP).longValueExact();
    return new VatAmounts(rate, gross, net, Math.subtractExact(gross, net));
  }

  public static List<VatAmounts> delivery(long gross, List<OrderItem> items) {
    if (gross == 0) return List.of();
    var weights = new TreeMap<Integer, Long>();
    for (var item : items) {
      if (!"digital".equals(item.getKind())) {
        if (item.getVatRate() == null) return List.of();
        weights.merge(item.getVatRate(), item.getLineTotalInGrosz(), Math::addExact);
      }
    }
    if (weights.isEmpty()) return List.of();
    long total = weights.values().stream().reduce(0L, Math::addExact);
    var result = new ArrayList<VatAmounts>();
    long allocated = 0;
    int index = 0;
    for (var entry : weights.entrySet()) {
      long share = ++index == weights.size() ? gross - allocated
          : BigDecimal.valueOf(gross).multiply(BigDecimal.valueOf(entry.getValue()))
              .divide(BigDecimal.valueOf(total), 0, RoundingMode.DOWN).longValueExact();
      allocated = Math.addExact(allocated, share);
      if (share > 0) result.add(of(share, entry.getKey()));
    }
    return List.copyOf(result);
  }
}
