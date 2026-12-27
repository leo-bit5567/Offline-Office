package org.example.officeshell;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Original, small local authoring packages. No templates/assets fetched from outside the app. */
public final class StarterDocuments {
    private StarterDocuments() {}
    private static final String XML = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>";
    private static final String R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
    private static final String CT = "application/vnd.openxmlformats-officedocument.";
    private static final String W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
    private static final String S = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";
    private static final String P = "http://schemas.openxmlformats.org/presentationml/2006/main";
    private static final String A = "http://schemas.openxmlformats.org/drawingml/2006/main";
    private static final String X = "http://www.w3.org/1999/xhtml";
    private static final String OFFICE = "urn:oasis:names:tc:opendocument:xmlns:office:1.0";

    public static byte[] create(String extension) throws IOException {
        Map<String,String> parts = new LinkedHashMap<>();
        switch (extension) {
            case "txt": return new byte[0];
            case "docx": word(parts); break;
            case "xlsx": sheet(parts); break;
            case "pptx": deck(parts); break;
            case "epub": book(parts); break;
            case "odt": odf(parts, false); break;
            case "ods": odf(parts, true); break;
            default: throw new IllegalArgumentException("Unsupported creation format");
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            for (Map.Entry<String,String> part : parts.entrySet()) {
                byte[] bytes = part.getValue().getBytes(StandardCharsets.UTF_8);
                ZipEntry entry = new ZipEntry(part.getKey());
                // A timestamp within the DOS range avoids extra timestamp fields
                // that would violate EPUB/ODF mimetype header requirements.
                entry.setTime(946684800000L);
                if (part.getKey().equals("mimetype")) {
                    CRC32 crc = new CRC32();
                    crc.update(bytes);
                    entry.setMethod(ZipEntry.STORED);
                    entry.setSize(bytes.length);
                    entry.setCompressedSize(bytes.length);
                    entry.setCrc(crc.getValue());
                }
                zip.putNextEntry(entry);
                zip.write(bytes);
                zip.closeEntry();
            }
        }
        return out.toByteArray();
    }

    private static String rel(String id, String type, String target) {
        return "<Relationship Id=\"" + id + "\" Type=\"" + R + "/" + type + "\" Target=\"" + target + "\"/>";
    }
    private static String rels(String children) {
        return XML + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" + children + "</Relationships>";
    }
    private static String override(String path, String type) {
        return "<Override PartName=\"/" + path + "\" ContentType=\"" + CT + type + "\"/>";
    }
    private static String types(String children) {
        return XML + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
            + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
            + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" + children + "</Types>";
    }
    private static void word(Map<String,String> p) {
        p.put("[Content_Types].xml", types(override("word/document.xml","wordprocessingml.document.main+xml")
            + override("word/styles.xml","wordprocessingml.styles+xml")));
        p.put("_rels/.rels", rels(rel("rId1","officeDocument","word/document.xml")));
        p.put("word/_rels/document.xml.rels", rels(rel("rId1","styles","styles.xml")));
        p.put("word/document.xml", XML + "<w:document xmlns:w=\"" + W + "\"><w:body><w:p><w:r><w:t/></w:r></w:p>"
            + "<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/><w:pgMar w:top=\"1440\" w:right=\"1440\" w:bottom=\"1440\" w:left=\"1440\" w:header=\"720\" w:footer=\"720\" w:gutter=\"0\"/></w:sectPr></w:body></w:document>");
        p.put("word/styles.xml", XML + "<w:styles xmlns:w=\"" + W + "\"><w:docDefaults><w:rPrDefault><w:rPr><w:sz w:val=\"22\"/><w:szCs w:val=\"22\"/></w:rPr></w:rPrDefault><w:pPrDefault><w:pPr/></w:pPrDefault></w:docDefaults>"
            + "<w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/><w:qFormat/></w:style>"
            + "<w:style w:type=\"paragraph\" w:styleId=\"Heading1\"><w:name w:val=\"heading 1\"/><w:basedOn w:val=\"Normal\"/><w:next w:val=\"Normal\"/><w:qFormat/><w:pPr><w:outlineLvl w:val=\"0\"/></w:pPr><w:rPr><w:b/><w:sz w:val=\"32\"/></w:rPr></w:style></w:styles>");
    }
    private static void sheet(Map<String,String> p) {
        p.put("[Content_Types].xml", types(override("xl/workbook.xml","spreadsheetml.sheet.main+xml")
            + override("xl/worksheets/sheet1.xml","spreadsheetml.worksheet+xml") + override("xl/styles.xml","spreadsheetml.styles+xml")));
        p.put("_rels/.rels", rels(rel("rId1","officeDocument","xl/workbook.xml")));
        p.put("xl/workbook.xml", XML + "<workbook xmlns=\"" + S + "\" xmlns:r=\"" + R + "\"><bookViews><workbookView/></bookViews><sheets><sheet name=\"Sheet1\" sheetId=\"1\" r:id=\"rId1\"/></sheets><calcPr calcMode=\"auto\"/></workbook>");
        p.put("xl/_rels/workbook.xml.rels", rels(rel("rId1","worksheet","worksheets/sheet1.xml") + rel("rId2","styles","styles.xml")));
        p.put("xl/worksheets/sheet1.xml", XML + "<worksheet xmlns=\"" + S + "\"><dimension ref=\"A1\"/><sheetViews><sheetView workbookViewId=\"0\"><selection activeCell=\"A1\" sqref=\"A1\"/></sheetView></sheetViews><sheetFormatPr defaultRowHeight=\"15\"/><sheetData><row r=\"1\"><c r=\"A1\"/></row></sheetData></worksheet>");
        p.put("xl/styles.xml", XML + "<styleSheet xmlns=\"" + S + "\"><fonts count=\"1\"><font><sz val=\"11\"/><name val=\"Arial\"/></font></fonts><fills count=\"2\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill></fills>"
            + "<borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders><cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs><cellXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/></cellXfs><cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles></styleSheet>");
    }

    private static String spTree(String children) {
        return "<p:spTree><p:nvGrpSpPr><p:cNvPr id=\"1\" name=\"\"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr>"
            + "<a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"0\" cy=\"0\"/><a:chOff x=\"0\" y=\"0\"/><a:chExt cx=\"0\" cy=\"0\"/></a:xfrm></p:grpSpPr>" + children + "</p:spTree>";
    }
    private static String presRoot(String name, String attrs, String children) {
        return XML + "<p:" + name + " xmlns:p=\"" + P + "\" xmlns:a=\"" + A + "\" xmlns:r=\"" + R + "\"" + attrs + ">" + children + "</p:" + name + ">";
    }
    private static void deck(Map<String,String> p) {
        p.put("[Content_Types].xml", types(override("ppt/presentation.xml","presentationml.presentation.main+xml")
            + override("ppt/slides/slide1.xml","presentationml.slide+xml") + override("ppt/slideMasters/slideMaster1.xml","presentationml.slideMaster+xml")
            + override("ppt/slideLayouts/slideLayout1.xml","presentationml.slideLayout+xml") + override("ppt/theme/theme1.xml","theme+xml")));
        p.put("_rels/.rels", rels(rel("rId1","officeDocument","ppt/presentation.xml")));
        p.put("ppt/presentation.xml", presRoot("presentation","", "<p:sldMasterIdLst><p:sldMasterId id=\"2147483648\" r:id=\"rId1\"/></p:sldMasterIdLst>"
            + "<p:sldIdLst><p:sldId id=\"256\" r:id=\"rId2\"/></p:sldIdLst><p:sldSz cx=\"12192000\" cy=\"6858000\" type=\"screen16x9\"/><p:notesSz cx=\"6858000\" cy=\"9144000\"/>"));
        p.put("ppt/_rels/presentation.xml.rels", rels(rel("rId1","slideMaster","slideMasters/slideMaster1.xml") + rel("rId2","slide","slides/slide1.xml")));
        // A real editable starter text box, not a fake rendered preview.
        String title = "<p:sp><p:nvSpPr><p:cNvPr id=\"2\" name=\"Title\"/><p:cNvSpPr txBox=\"1\"/><p:nvPr/></p:nvSpPr><p:spPr><a:xfrm><a:off x=\"914400\" y=\"914400\"/><a:ext cx=\"10363200\" cy=\"1371600\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom><a:noFill/><a:ln><a:noFill/></a:ln></p:spPr>"
            + "<p:txBody><a:bodyPr wrap=\"square\"/><a:lstStyle/><a:p><a:r><a:rPr lang=\"en-US\" sz=\"3200\" b=\"1\"/><a:t>Title</a:t></a:r></a:p></p:txBody></p:sp>";
        p.put("ppt/slides/slide1.xml", presRoot("sld","", "<p:cSld>" + spTree(title) + "</p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr>"));
        p.put("ppt/slides/_rels/slide1.xml.rels", rels(rel("rId1","slideLayout","../slideLayouts/slideLayout1.xml")));
        p.put("ppt/slideLayouts/slideLayout1.xml", presRoot("sldLayout"," type=\"blank\" preserve=\"1\"", "<p:cSld name=\"Blank\">" + spTree("") + "</p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr>"));
        p.put("ppt/slideLayouts/_rels/slideLayout1.xml.rels", rels(rel("rId1","slideMaster","../slideMasters/slideMaster1.xml")));
        p.put("ppt/slideMasters/slideMaster1.xml", presRoot("sldMaster","",
            "<p:cSld name=\"Office\">" + spTree("") + "</p:cSld><p:clrMap bg1=\"lt1\" tx1=\"dk1\" bg2=\"lt2\" tx2=\"dk2\" accent1=\"accent1\" accent2=\"accent2\" accent3=\"accent3\" accent4=\"accent4\" accent5=\"accent5\" accent6=\"accent6\" hlink=\"hlink\" folHlink=\"folHlink\"/><p:sldLayoutIdLst><p:sldLayoutId id=\"2147483649\" r:id=\"rId1\"/></p:sldLayoutIdLst><p:txStyles><p:titleStyle/><p:bodyStyle/><p:otherStyle/></p:txStyles>"));
        p.put("ppt/slideMasters/_rels/slideMaster1.xml.rels", rels(rel("rId1","slideLayout","../slideLayouts/slideLayout1.xml") + rel("rId2","theme","../theme/theme1.xml")));
        String[] colorNames = {"dk1","lt1","dk2","lt2","accent1","accent2","accent3","accent4","accent5","accent6","hlink","folHlink"};
        String[] colors = {"151A20","FFFFFF","334155","F1F5F9","3168A7","15865B","9C588A","B16D37","526EC1","367C93","1456B8","77469E"};
        StringBuilder scheme = new StringBuilder();
        for (int i = 0; i < colors.length; i++) scheme.append("<a:").append(colorNames[i]).append("><a:srgbClr val=\"").append(colors[i]).append("\"/></a:").append(colorNames[i]).append(">");
        String font = "<a:latin typeface=\"Arial\"/><a:ea typeface=\"\"/><a:cs typeface=\"Arial\"/>";
        String fill = "<a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill>";
        String line = "<a:ln w=\"9525\">" + fill + "</a:ln>";
        String effect = "<a:effectStyle><a:effectLst/></a:effectStyle>";
        p.put("ppt/theme/theme1.xml", XML + "<a:theme xmlns:a=\"" + A + "\" name=\"Office\"><a:themeElements><a:clrScheme name=\"Office\">" + scheme + "</a:clrScheme><a:fontScheme name=\"Office\"><a:majorFont>" + font + "</a:majorFont><a:minorFont>" + font + "</a:minorFont></a:fontScheme><a:fmtScheme name=\"Office\"><a:fillStyleLst>" + fill + fill + fill + "</a:fillStyleLst><a:lnStyleLst>" + line + line + line + "</a:lnStyleLst><a:effectStyleLst>" + effect + effect + effect + "</a:effectStyleLst><a:bgFillStyleLst>" + fill + fill + fill + "</a:bgFillStyleLst></a:fmtScheme></a:themeElements></a:theme>");
    }
    private static void book(Map<String,String> p) {
        p.put("mimetype","application/epub+zip");
        p.put("META-INF/container.xml", XML + "<container xmlns=\"urn:oasis:names:tc:opendocument:xmlns:container\" version=\"1.0\"><rootfiles><rootfile full-path=\"EPUB/package.opf\" media-type=\"application/oebps-package+xml\"/></rootfiles></container>");
        p.put("EPUB/package.opf", XML + "<package xmlns=\"http://www.idpf.org/2007/opf\" version=\"3.0\" unique-identifier=\"uid\"><metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\"><dc:identifier id=\"uid\">urn:uuid:" + UUID.randomUUID() + "</dc:identifier><dc:title>Untitled</dc:title><dc:language>en</dc:language><meta property=\"dcterms:modified\">" + Instant.now().truncatedTo(ChronoUnit.SECONDS) + "</meta></metadata><manifest><item id=\"nav\" href=\"nav.xhtml\" media-type=\"application/xhtml+xml\" properties=\"nav\"/><item id=\"ch1\" href=\"chapter.xhtml\" media-type=\"application/xhtml+xml\"/><item id=\"style\" href=\"style.css\" media-type=\"text/css\"/></manifest><spine><itemref idref=\"ch1\"/></spine></package>");
        p.put("EPUB/nav.xhtml", XML + "<html xmlns=\"" + X + "\" xmlns:epub=\"http://www.idpf.org/2007/ops\" xml:lang=\"en\"><head><title>Contents</title></head><body><nav epub:type=\"toc\"><h1>Contents</h1><ol><li><a href=\"chapter.xhtml\">Chapter 1</a></li></ol></nav></body></html>");
        p.put("EPUB/chapter.xhtml", XML + "<html xmlns=\"" + X + "\" xml:lang=\"en\"><head><title>Chapter 1</title><link rel=\"stylesheet\" href=\"style.css\"/></head><body><h1>Chapter 1</h1><p>Start writing here.</p></body></html>");
        p.put("EPUB/style.css","body { margin: 1em; } img { max-width: 100%; }");
    }
    private static void odf(Map<String,String> p, boolean sheet) {
        String mime = "application/vnd.oasis.opendocument." + (sheet ? "spreadsheet" : "text");
        p.put("mimetype",mime);
        String root = " xmlns:office=\"" + OFFICE + "\" xmlns:text=\"urn:oasis:names:tc:opendocument:xmlns:text:1.0\" xmlns:table=\"urn:oasis:names:tc:opendocument:xmlns:table:1.0\" office:version=\"1.3\"";
        String body = sheet ? "<office:spreadsheet><table:table table:name=\"Sheet1\"><table:table-column/><table:table-row><table:table-cell/></table:table-row></table:table></office:spreadsheet>" : "<office:text><text:p/></office:text>";
        p.put("content.xml", XML + "<office:document-content" + root + "><office:automatic-styles/><office:body>" + body + "</office:body></office:document-content>");
        p.put("styles.xml", XML + "<office:document-styles" + root + "><office:styles/><office:automatic-styles/><office:master-styles/></office:document-styles>");
        p.put("META-INF/manifest.xml", XML + "<manifest:manifest xmlns:manifest=\"urn:oasis:names:tc:opendocument:xmlns:manifest:1.0\" manifest:version=\"1.3\"><manifest:file-entry manifest:full-path=\"/\" manifest:version=\"1.3\" manifest:media-type=\"" + mime + "\"/><manifest:file-entry manifest:full-path=\"content.xml\" manifest:media-type=\"text/xml\"/><manifest:file-entry manifest:full-path=\"styles.xml\" manifest:media-type=\"text/xml\"/></manifest:manifest>");
    }
}
