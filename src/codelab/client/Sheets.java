package codelab.client;

import java.io.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/**
 * Reads and writes simple spreadsheets: Excel (.xlsx) and CSV. An .xlsx file is a zip of XML
 * files, so Java's own libraries are enough. Only the first sheet is read.
 */
public final class Sheets {
    private static final int MAX_FILE = 5 * 1024 * 1024;
    /** Limits how far a part may expand, so a booby-trapped zip cannot exhaust memory. */
    private static final int MAX_PART = 20 * 1024 * 1024;
    private static final int MAX_ROWS = 2000;
    private static final int MAX_COLUMNS = 40;

    private Sheets() {}

    public static List<List<String>> read(Path file) throws IOException {
        if (Files.size(file) > MAX_FILE) throw new IOException("The file is larger than 5 MB.");
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.endsWith(".csv")) return parseCsv(Files.readString(file, StandardCharsets.UTF_8));
        if (name.endsWith(".xlsx")) return readXlsx(file);
        throw new IOException(name.endsWith(".xls")
                ? "Old .xls files are not supported. In Excel, choose Save As and pick .xlsx."
                : "Choose an Excel (.xlsx) or CSV file.");
    }

    public static List<List<String>> parseCsv(String text) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        if (text.startsWith("﻿")) text = text.substring(1);
        for (int i = 0; i < text.length() && rows.size() < MAX_ROWS; i++) {
            char c = text.charAt(i);
            if (quoted) {
                if (c != '"') cell.append(c);
                else if (i + 1 < text.length() && text.charAt(i + 1) == '"') cell.append(text.charAt(++i));
                else quoted = false;
            } else if (c == '"') quoted = true;
            else if (c == ',') {
                row.add(cell.toString());
                cell.setLength(0);
            } else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
                row.add(cell.toString());
                cell.setLength(0);
                rows.add(row);
                row = new ArrayList<>();
            } else cell.append(c);
        }
        if (cell.length() > 0 || !row.isEmpty()) {
            row.add(cell.toString());
            rows.add(row);
        }
        return rows;
    }

    private static List<List<String>> readXlsx(Path file) throws IOException {
        try (ZipFile zip = new ZipFile(file.toFile())) {
            List<String> shared = sharedStrings(zip);
            ZipEntry sheet = zip.stream()
                    .filter(e -> e.getName().matches("xl/worksheets/sheet\\d+\\.xml"))
                    .min(Comparator.comparingInt(e -> Integer.parseInt(e.getName().replaceAll("\\D", ""))))
                    .orElseThrow(() -> new IOException("No sheet was found in this Excel file."));
            return rows(open(zip, sheet), shared);
        } catch (XMLStreamException | IllegalArgumentException e) {
            throw new IOException("This Excel file could not be read. Save it again as .xlsx.");
        }
    }

    private static XMLStreamReader open(ZipFile zip, ZipEntry entry) throws IOException, XMLStreamException {
        byte[] bytes;
        try (InputStream in = zip.getInputStream(entry)) {
            bytes = in.readNBytes(MAX_PART + 1);
        }
        if (bytes.length > MAX_PART) throw new IOException("This Excel file is too large.");
        XMLInputFactory factory = XMLInputFactory.newFactory();
        // No external entities or DTDs: a spreadsheet must not be able to read other files.
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        return factory.createXMLStreamReader(new ByteArrayInputStream(bytes));
    }

    private static List<String> sharedStrings(ZipFile zip) throws IOException, XMLStreamException {
        List<String> out = new ArrayList<>();
        ZipEntry entry = zip.getEntry("xl/sharedStrings.xml");
        if (entry == null) return out;
        XMLStreamReader xml = open(zip, entry);
        StringBuilder text = new StringBuilder();
        boolean phonetic = false;
        while (xml.hasNext()) {
            int event = xml.next();
            if (event == XMLStreamConstants.START_ELEMENT) {
                String tag = xml.getLocalName();
                if (tag.equals("si")) text.setLength(0);
                else if (tag.equals("rPh")) phonetic = true;
                else if (tag.equals("t") && !phonetic) text.append(xml.getElementText());
            } else if (event == XMLStreamConstants.END_ELEMENT) {
                if (xml.getLocalName().equals("si")) out.add(text.toString());
                else if (xml.getLocalName().equals("rPh")) phonetic = false;
            }
        }
        return out;
    }

    private static List<List<String>> rows(XMLStreamReader xml, List<String> shared) throws XMLStreamException {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = null;
        String type = "";
        int column = 0;
        StringBuilder value = new StringBuilder();
        while (xml.hasNext()) {
            int event = xml.next();
            if (event == XMLStreamConstants.START_ELEMENT) {
                switch (xml.getLocalName()) {
                    case "row" -> row = new ArrayList<>();
                    case "c" -> {
                        String reference = xml.getAttributeValue(null, "r");
                        type = Objects.toString(xml.getAttributeValue(null, "t"), "");
                        column = reference == null ? (row == null ? 0 : row.size()) : columnOf(reference);
                        value.setLength(0);
                    }
                    case "v", "t" -> value.append(xml.getElementText());
                    default -> {}
                }
            } else if (event == XMLStreamConstants.END_ELEMENT) {
                if (xml.getLocalName().equals("c") && row != null && column < MAX_COLUMNS) {
                    while (row.size() < column) row.add("");
                    String text = cellText(type, value.toString(), shared);
                    if (row.size() == column) row.add(text);
                    else row.set(column, text);
                } else if (xml.getLocalName().equals("row") && row != null) {
                    rows.add(row);
                    row = null;
                    if (rows.size() >= MAX_ROWS) break;
                }
            }
        }
        return rows;
    }

    private static String cellText(String type, String raw, List<String> shared) {
        if (raw.isEmpty()) return "";
        if (type.equals("s")) {
            int index = Integer.parseInt(raw.strip());
            return index >= 0 && index < shared.size() ? shared.get(index) : "";
        }
        if (type.isEmpty() || type.equals("n")) {
            try {
                // Excel may store a long roll number as 2.5E10. Show it in full.
                return new BigDecimal(raw.strip()).stripTrailingZeros().toPlainString();
            } catch (NumberFormatException e) {
                return raw;
            }
        }
        return raw;
    }

    /** "C12" is column 2, counting from 0. */
    private static int columnOf(String reference) {
        int column = 0;
        for (int i = 0; i < reference.length() && Character.isLetter(reference.charAt(i)) && column < 20_000; i++)
            column = column * 26 + (Character.toUpperCase(reference.charAt(i)) - 'A' + 1);
        return Math.max(0, column - 1);
    }

    /** Writes a one-sheet .xlsx file. Every cell is stored as text, so nothing is run as a formula. */
    public static void writeXlsx(Path file, List<List<String>> rows) throws IOException {
        String main = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";
        String rels = "http://schemas.openxmlformats.org/package/2006/relationships";
        String office = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
        StringBuilder sheet = new StringBuilder("<worksheet xmlns=\"" + main + "\"><cols>"
                + "<col min=\"1\" max=\"12\" width=\"22\" customWidth=\"1\"/></cols><sheetData>");
        for (int r = 0; r < rows.size(); r++) {
            sheet.append("<row r=\"").append(r + 1).append("\">");
            for (int c = 0; c < rows.get(r).size(); c++) {
                sheet.append("<c r=\"").append((char) ('A' + Math.min(c, 25))).append(r + 1)
                        .append("\" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                        .append(escape(rows.get(r).get(c))).append("</t></is></c>");
            }
            sheet.append("</row>");
        }
        sheet.append("</sheetData></worksheet>");
        Map<String, String> parts = new LinkedHashMap<>();
        parts.put("[Content_Types].xml", "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                + "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>"
                + "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/></Types>");
        parts.put("_rels/.rels", "<Relationships xmlns=\"" + rels + "\"><Relationship Id=\"rId1\" Type=\"" + office
                + "/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>");
        parts.put("xl/workbook.xml", "<workbook xmlns=\"" + main + "\" xmlns:r=\"" + office
                + "\"><sheets><sheet name=\"Sheet1\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>");
        parts.put("xl/_rels/workbook.xml.rels", "<Relationships xmlns=\"" + rels + "\"><Relationship Id=\"rId1\" Type=\""
                + office + "/worksheet\" Target=\"worksheets/sheet1.xml\"/></Relationships>");
        parts.put("xl/worksheets/sheet1.xml", sheet.toString());
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(file))) {
            for (Map.Entry<String, String> part : parts.entrySet()) {
                zip.putNextEntry(new ZipEntry(part.getKey()));
                zip.write(("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n" + part.getValue())
                        .getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
    }

    private static String escape(String s) {
        StringBuilder out = new StringBuilder();
        s.codePoints().filter(c -> c == '\t' || c == '\n' || c >= 32).forEach(c -> {
            if (c == '&') out.append("&amp;");
            else if (c == '<') out.append("&lt;");
            else if (c == '>') out.append("&gt;");
            else out.appendCodePoint(c);
        });
        return out.toString();
    }
}
