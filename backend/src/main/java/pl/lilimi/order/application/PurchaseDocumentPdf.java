package pl.lilimi.order.application;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

@Component
public class PurchaseDocumentPdf {
  public byte[] render(PurchaseDocumentData data) {
    return PurchaseDocumentLayout.render(data);
  }

  private static final float FONT_SIZE = 10;
  private static final float MARGIN = 48;
  private static final float LINE_HEIGHT = 15;

  public byte[] render(String text) {
    try (var document = new PDDocument();
         var fontStream = getClass().getResourceAsStream("/fonts/NotoSans-Regular.ttf");
         var output = new ByteArrayOutputStream()) {
      if (fontStream == null) {
        throw new IllegalStateException("Purchase document font is missing");
      }
      var font = PDType0Font.load(document, fontStream);
      PDImageXObject logo;

      try (var logoStream = getClass().getResourceAsStream(
        "/images/lilimi-logo-dark.png"
      )) {
        if (logoStream == null) {
          throw new IllegalStateException("Purchase document logo is missing");
        }

        logo = PDImageXObject.createFromByteArray(
          document,
          logoStream.readAllBytes(),
          "Lilimi logo"
        );
      }

      float logoWidth = 110;
      float logoHeight = logoWidth * logo.getHeight() / logo.getWidth();
      float bodyTop = PDRectangle.A4.getHeight()
        - MARGIN - logoHeight - 28;
      var lines = wrap(text, font);
      int linesPerPage = (int) (
        (bodyTop - MARGIN - 25) / LINE_HEIGHT
      );
      for (int first = 0; first < lines.size();) {
        int end = Math.min(first + linesPerPage, lines.size());
        if (end < lines.size()) {
          // Prefer a paragraph boundary so short address and item blocks stay together.
          for (int candidate = end; candidate > first + linesPerPage / 2; candidate--) {
            if (lines.get(candidate).isBlank()) {
              end = candidate;
              break;
            }
          }
        }
        var page = new PDPage(PDRectangle.A4);
        document.addPage(page);
        try (var content = new PDPageContentStream(document, page)) {
          content.drawImage(
            logo,
            MARGIN,
            PDRectangle.A4.getHeight() - MARGIN - logoHeight,
            logoWidth,
            logoHeight
          );
          content.beginText();
          content.setFont(font, FONT_SIZE);
          content.setLeading(LINE_HEIGHT);
          content.newLineAtOffset(MARGIN, bodyTop);
          for (var line : lines.subList(first, end)) {
            content.showText(line);
            content.newLine();
          }
          content.endText();
          content.beginText();
          content.setFont(font, 9);
          content.newLineAtOffset(MARGIN, 30);
          content.showText(
            "Lilimi Studio  |  +48 727 678 500  |  "
              + document.getNumberOfPages()
          );
          content.endText();
        }
        first = end;
        while (first < lines.size() && lines.get(first).isBlank()) {
          first++;
        }
      }
      document.getDocumentInformation().setTitle(lines.getFirst());
      document.save(output);
      return output.toByteArray();
    } catch (IOException exception) {
      throw new IllegalStateException("Could not generate purchase document", exception);
    }
  }

  private static List<String> wrap(String text, PDType0Font font) throws IOException {
    var lines = new ArrayList<String>();
    float width = PDRectangle.A4.getWidth() - 2 * MARGIN;
    for (String paragraph : text.split("\\R", -1)) {
      var line = new StringBuilder();
      for (int codepoint : paragraph.codePoints().toArray()) {
        if (Character.isISOControl(codepoint)) {
          codepoint = ' ';
        }
        String glyph = new String(Character.toChars(codepoint));
        try {
          font.encode(glyph);
        } catch (IllegalArgumentException unsupported) {
          glyph = "?";
        }
        line.append(glyph);
        if (font.getStringWidth(line.toString()) / 1000 * FONT_SIZE > width) {
          int breakAt = line.lastIndexOf(" ");
          if (breakAt <= 0) {
            breakAt = line.length() - glyph.length();
          }
          lines.add(line.substring(0, breakAt));
          line = new StringBuilder(line.substring(breakAt).stripLeading());
        }
      }
      lines.add(line.toString());
    }
    return lines;
  }
}
