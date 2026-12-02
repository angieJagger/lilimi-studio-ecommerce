package pl.lilimi.order.application;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;

/** Structured purchase confirmation; amounts are snapshots, never recalculated here. */
final class PurchaseDocumentLayout {
  private static final float LEFT = 42, RIGHT = 553, BOTTOM = 65;
  private final PDDocument document;
  private final PDType0Font font;
  private final PDImageXObject logo;
  private final PurchaseDocumentData data;
  private PDPageContentStream content;
  private float y;

  private PurchaseDocumentLayout(PDDocument document, PDType0Font font,
      PDImageXObject logo, PurchaseDocumentData data) {
    this.document = document;
    this.font = font;
    this.logo = logo;
    this.data = data;
  }

  static byte[] render(PurchaseDocumentData data) {
    try (var document = new PDDocument();
         var fontStream = PurchaseDocumentLayout.class.getResourceAsStream("/fonts/NotoSans-Regular.ttf");
         var logoStream = PurchaseDocumentLayout.class.getResourceAsStream("/images/lilimi-logo-dark.png");
         var output = new ByteArrayOutputStream()) {
      if (fontStream == null || logoStream == null) {
        throw new IllegalStateException("Purchase document font or logo is missing");
      }
      var font = PDType0Font.load(document, fontStream);
      var logo = PDImageXObject.createFromByteArray(document, logoStream.readAllBytes(), "Lilimi");
      var layout = new PurchaseDocumentLayout(document, font, logo, data);
      try {
        layout.draw();
      } finally {
        if (layout.content != null) layout.content.close();
      }
      // Add total page count only after all pages exist.
      for (int i = 0; i < document.getNumberOfPages(); i++) {
        try (var footer = new PDPageContentStream(document, document.getPage(i),
            PDPageContentStream.AppendMode.APPEND, true, true)) {
          layout.content = footer;
          layout.line(LEFT, 50, RIGHT, 50);
          layout.text(LEFT, 35, "Lilimi Studio | " + data.sellerEmail(), 8);
          layout.right(RIGHT, 35, (i + 1) + " / " + document.getNumberOfPages(), 8);
        }
      }
      document.getDocumentInformation().setTitle(data.polish() ? "Dowód sprzedaży" : "Proof of purchase");
      document.save(output);
      return output.toByteArray();
    } catch (IOException exception) {
      throw new IllegalStateException("Could not generate purchase document", exception);
    }
  }

  private String tr(String pl, String en) { return data.polish() ? pl : en; }

  private void page() throws IOException {
    if (content != null) content.close();
    var page = new PDPage(PDRectangle.A4);
    document.addPage(page);
    content = new PDPageContentStream(document, page);
    float width = 142;
    float height = Math.min(60, width * logo.getHeight() / logo.getWidth());
    width = height * logo.getWidth() / logo.getHeight();
    content.drawImage(logo, LEFT, 757, width, height);
    text(340, 789, tr("Data zamówienia: ", "Order date: ") + data.orderDate(), 8);
    text(340, 773, tr("Data płatności: ", "Payment date: ") + data.paymentDate(), 8);
    line(LEFT, 739, RIGHT, 739);
    y = 718;
    if (data.sandbox()) {
      band(LEFT, y, RIGHT - LEFT, tr("TRYB TESTOWY — płatność Stripe Sandbox",
          "TEST MODE — Stripe Sandbox payment"));
      y -= 31;
    }
  }

  private void ensure(float height) throws IOException {
    if (y - height < BOTTOM) page();
  }

  private void draw() throws IOException {
    page();
    band(LEFT, y, 244, tr("SPRZEDAWCA", "SELLER"));
    band(309, y, 244, tr("NABYWCA", "BUYER"));
    y -= 25;
    var seller = wrap(data.sellerDetails(), 230, 9);
    var buyer = wrap(data.buyerName() + "\n" + data.buyerEmail(), 230, 9);
    int count = Math.max(seller.size(), buyer.size());
    for (int i = 0; i < count; i++) {
      ensure(15);
      if (i < seller.size()) text(49, y, seller.get(i), 9);
      if (i < buyer.size()) text(316, y, buyer.get(i), 9);
      y -= 14;
    }
    ensure(105);
    y -= 22;
    text(LEFT, y, tr("Dowód sprzedaży", "Proof of purchase"), 19);
    y -= 23;
    block(tr("Numer dokumentu: ", "Document reference: ") + data.documentNumber(), 511, 8);
    block(tr("Numer zamówienia: ", "Order reference: ") + data.orderReference(), 511, 8);
    y -= 12;
    tableHeader();
    int position = 1;
    for (var item : data.items()) {
      var description = new ArrayList<String>(wrap(item.name(), 166, 9));
      for (String detail : item.details()) description.addAll(wrap(detail, 166, 8));
      int offset = 0;
      while (offset < description.size()) {
        if (y - 30 < BOTTOM) { page(); tableHeader(); }
        int available = Math.max(1, (int) ((y - BOTTOM - 14) / 13));
        int end = Math.min(description.size(), offset + available);
        float height = (end - offset) * 13 + 14;
        float top = y;
        if (offset == 0) {
          text(47, y - 17, Integer.toString(position), 8);
          right(267, y - 17, Integer.toString(item.quantity()), 8);
          right(325, y - 17, item.unitPrice(), 7);
          right(390, y - 17, item.netTotal(), 7);
          right(425, y - 17, item.vatRate(), 8);
          right(485, y - 17, item.vatTotal(), 7);
          right(548, y - 17, item.total(), 7);
        }
        for (int i = offset; i < end; i++) text(70, top - 17 - (i - offset) * 13,
            description.get(i), i == 0 ? 9 : 8);
        y -= height;
        for (float x : new float[]{42, 64, 244, 272, 330, 395, 430, 490, 553}) line(x, top, x, y);
        line(LEFT, y, RIGHT, y);
        offset = end;
      }
      position++;
    }
    y -= 25;
    if (!data.taxes().isEmpty()) {
      ensure(50);
      band(LEFT, y, 511, tr("ROZLICZENIE VAT", "VAT BREAKDOWN"));
      y -= 26;
      text(49, y, tr("Stawka", "Rate"), 8);
      right(285, y, tr("Netto", "Net"), 8);
      right(415, y, "VAT", 8);
      right(546, y, tr("Brutto", "Gross"), 8);
      y -= 19;
      for (var tax : data.taxes()) {
        ensure(22);
        text(49, y, tax.rate(), 9);
        right(285, y, tax.net(), 9);
        right(415, y, tax.vat(), 9);
        right(546, y, tax.gross(), 9);
        y -= 21;
      }
      y -= 15;
    }
    ensure(145);
    band(309, y, 244, tr("PODSUMOWANIE", "SUMMARY"));
    y -= 28;
    total(tr("Produkty", "Items"), data.subtotal(), 9);
    total(tr("Dostawa", "Delivery"), data.deliveryPrice(), 9);
    if (data.netTotal() != null) total(tr("Razem netto", "Net total"), data.netTotal(), 9);
    total(tr("Razem / zapłacono", "Total / paid"), data.total(), 12);
    y -= 14;
    ensure(40);
    band(LEFT, y, 511, tr("PŁATNOŚĆ I REALIZACJA", "PAYMENT AND DELIVERY"));
    y -= 26;
    block(tr("Status płatności: Opłacono", "Payment status: Paid"), 511, 9);
    block(
      tr("Sposób płatności: ", "Payment method: ")
        + data.paymentMethod(),
      511,
      9
    );
    for (var detail : data.deliveryDetails()) block(detail, 511, 9);
    y -= 12;
    block(tr("Dziękujemy za zakupy w Lilimi Studio.", "Thank you for shopping with Lilimi Studio."), 511, 10);
    block(tr("Kontakt w sprawie zamówienia: ", "Questions about your order: ") + data.sellerEmail(), 511, 9);
    if (data.footer() != null && !data.footer().isBlank()) {
      y -= 8;
      block(data.footer(), 511, 8);
    }
  }

  private void total(String label, String amount, float size) throws IOException {
    text(316, y, label, size);
    right(546, y, amount, size);
    y -= 23;
  }

  private void tableHeader() throws IOException {
    ensure(55);
    band(LEFT, y - 10, 511, "");
    band(LEFT, y - 24, 511, "");
    text(47, y - 10, tr("Lp.", "No."), 7);
    text(70, y - 10, tr("Produkt / wariant", "Product / variant"), 8);
    text(248, y - 10, tr("Ilość", "Qty"), 7);
    text(277, y - 10, tr("Cena szt.", "Unit price"), 7);
    text(277, y - 24, tr("netto", "net"), 7);
    text(335, y - 10, tr("Wartość", "Amount"), 7);
    text(335, y - 24, tr("netto", "net"), 7);
    text(400, y - 10, "VAT", 7);
    text(435, y - 10, tr("Kwota", "Amount"), 7);
    text(435, y - 24, "VAT", 7);
    text(495, y - 10, tr("Wartość", "Amount"), 7);
    text(495, y - 24, tr("brutto", "gross"), 7);
    y -= 37;
    line(LEFT, y, RIGHT, y);
  }

  private void block(String value, float width, float size) throws IOException {
    for (var row : wrap(value, width, size)) {
      ensure(15);
      text(LEFT, y, row, size);
      y -= 15;
    }
  }

  private List<String> wrap(String value, float width, float size) throws IOException {
    var result = new ArrayList<String>();
    for (String paragraph : (value == null ? "" : value).split("\\R", -1)) {
      var row = new StringBuilder();
      for (int cp : paragraph.codePoints().toArray()) {
        String glyph = clean(new String(Character.toChars(cp)));
        if (!row.isEmpty() && measure(row + glyph, size) > width) {
          int space = row.lastIndexOf(" ");
          if (space > 0) {
            result.add(row.substring(0, space));
            row = new StringBuilder(row.substring(space + 1));
          } else {
            result.add(row.toString());
            row.setLength(0);
          }
        }
        row.append(glyph);
      }
      result.add(row.toString());
    }
    return result;
  }

  private String clean(String value) throws IOException {
    var result = new StringBuilder();
    for (int cp : value.codePoints().toArray()) {
      String glyph = Character.isISOControl(cp) ? " " : new String(Character.toChars(cp));
      try { font.encode(glyph); } catch (IllegalArgumentException unsupported) { glyph = "?"; }
      result.append(glyph);
    }
    return result.toString();
  }

  private float measure(String value, float size) throws IOException {
    return font.getStringWidth(clean(value)) / 1000 * size;
  }

  private void text(float x, float baseline, String value, float size) throws IOException {
    content.setNonStrokingColor(51 / 255f, 43 / 255f, 67 / 255f);
    content.beginText(); content.setFont(font, size);
    content.newLineAtOffset(x, baseline); content.showText(clean(value)); content.endText();
  }

  private void right(float x, float baseline, String value, float size) throws IOException {
    text(x - measure(value, size), baseline, value, size);
  }

  private void line(float x1, float y1, float x2, float y2) throws IOException {
    content.setStrokingColor(189 / 255f, 179 / 255f, 203 / 255f);
    content.setLineWidth(.5f); content.moveTo(x1, y1); content.lineTo(x2, y2); content.stroke();
  }

  private void band(float x, float baseline, float width, String label) throws IOException {
    content.setNonStrokingColor(238 / 255f, 233 / 255f, 246 / 255f);
    content.addRect(x, baseline - 5, width, 19); content.fill();
    text(x + 7, baseline, label, 9);
  }
}
