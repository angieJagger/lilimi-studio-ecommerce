package pl.lilimi.order.application;

import org.springframework.stereotype.Component;

@Component
public class PurchaseDocumentPdf {

  public byte[] render(PurchaseDocumentData data) {
    return PurchaseDocumentLayout.render(data);
  }
}
