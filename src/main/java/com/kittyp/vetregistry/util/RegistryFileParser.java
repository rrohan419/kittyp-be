package com.kittyp.vetregistry.util;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.springframework.http.HttpStatus;

import com.kittyp.common.exception.CustomException;
import com.kittyp.vetregistry.dto.VetRegistryModels.OfficialStatus;
import com.kittyp.vetregistry.dto.VetRegistryModels.SyncCandidateRow;

/**
 * Zero-new-dependency parser for authorized council registry files ({@code .csv}, {@code .xlsx}, and {@code .pdf}).
 * Reads only registration number + registered name (+ optional category/status) and discards all PII immediately.
 */
public final class RegistryFileParser {

    public static final long MAX_UPLOAD_BYTES = 15L * 1024L * 1024L;
    private static final long MAX_UNCOMPRESSED_XML_BYTES = 50L * 1024L * 1024L;
    private static final int MAX_ROWS = 200_000;

    private static final Set<String> REG_NO_HEADERS = Set.of(
            "registrationno", "registrationnumber", "regno", "regnumber", "provisionalregistrationno");
    private static final Set<String> NAME_HEADERS = Set.of(
            "fullname", "name", "registeredname", "veterinarianname", "doctorname");
    private static final Set<String> CATEGORY_HEADERS = Set.of(
            "category", "regtype", "registrationcategory", "registrationtype", "type");
    private static final Set<String> STATUS_HEADERS = Set.of(
            "status", "registrationstatus", "officialstatus", "remark");
    private static final Set<String> SOURCE_ID_HEADERS = Set.of(
            "id", "sourcerecordid", "recordid");

    // Official PDF patterns
    private static final Pattern RSVC_ROW = Pattern.compile(
            "^\\s*\\d+\\s+([A-Za-z0-9/\\-_]+)\\s+((?:Dr\\.?|Mr\\.?|Mrs\\.?|Ms\\.?)\\s+.+?)\\s+\\d{2}\\.\\d{2}\\.\\d{4}\\b");
    private static final Pattern GVC_SR_LINE = Pattern.compile(
            "^\\s*\\d+\\s+([A-Z][A-Z\\s.'\\-/]+?)\\s+\\d{2}/\\d{2}/\\d{4}\\b");
    private static final Pattern GVC_REG = Pattern.compile("(GujSVC\\s*/\\s*[A-Za-z0-9]+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern IVPR_SR_START = Pattern.compile("^(\\d{1,4})\\s+([A-Za-z].*)$");
    private static final Pattern IVPR_COUNCIL_REG = Pattern.compile(
            "(APSVC|ASMSVC|ARSVC|AVC|BRVC|BVC|CHVC|CGSVC|CSVC|DVC|GSVC|GUJSVC|HPSVC|HVC|JKVC|JKVRT|JHVC|JSVC|KSVC|KVC|MPSVC|MSVC|MNSVC|MLSVC|MZSVC|NLSVC|NSVC|OVC|OSVC|PSVC|RSVC|SKSVC|SSVC|TNSVC|TSVC|TRVC|TVC|UKVC|UPVC|WBVC|VCI)(?:NO\\.?|REG\\.?NO\\.?)?[/\\-:]*([0-9]{2,7})(?:[/\\-](?:19|20)[0-9]{2})?",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern IVPR_NUM_FIRST = Pattern.compile(
            "([0-9]{2,7})[/\\-]?(RSVC|UPVC|MPSVC|MSVC|TNSVC|WBVC|KSVC|KVC|BVC|PSVC|HVC|TSVC|APSVC)",
            Pattern.CASE_INSENSITIVE);

    private RegistryFileParser() {
    }

    public static List<SyncCandidateRow> parse(InputStream input, String filename) {
        return parse(input, filename, null);
    }

    public static List<SyncCandidateRow> parse(InputStream input, String filename, String councilCode) {
        if (input == null) {
            throw new CustomException("Upload file is empty.", HttpStatus.BAD_REQUEST);
        }
        String lower = filename == null ? "" : filename.trim().toLowerCase(Locale.ROOT);
        try {
            if (lower.endsWith(".csv")) {
                return mapRows(parseCsv(input));
            }
            if (lower.endsWith(".xlsx")) {
                return mapRows(parseXlsx(input));
            }
            if (lower.endsWith(".pdf")) {
                return parsePdf(input, councilCode);
            }
            throw new CustomException("Only .csv, .xlsx, and .pdf files are supported.", HttpStatus.BAD_REQUEST);
        } catch (CustomException e) {
            throw e;
        } catch (Exception e) {
            throw new CustomException("Could not parse uploaded registry file: " + e.getMessage(),
                    HttpStatus.BAD_REQUEST, e);
        }
    }

    public static List<SyncCandidateRow> parsePdf(InputStream input, String councilCode) throws IOException {
        String code = councilCode == null ? "" : councilCode.trim().toUpperCase(Locale.ROOT);
        try (PDDocument doc = PDDocument.load(input)) {
            return switch (code) {
                case "RJ_SVC" -> parseRsvcPdf(doc);
                case "GJ_VC" -> parseGvcPdf(doc);
                case "VCI_IVPR" -> parseIvprPdf(doc);
                default -> {
                    // Fallback: auto-detect by checking first 2 pages of text
                    PDFTextStripper probe = new PDFTextStripper();
                    probe.setSortByPosition(true);
                    probe.setStartPage(1);
                    probe.setEndPage(Math.min(2, doc.getNumberOfPages()));
                    String sample = probe.getText(doc);
                    if (sample.contains("GujSVC") || sample.contains("Gujarat State Veterinary")) {
                        yield parseGvcPdf(doc);
                    }
                    if (sample.contains("RAJASTHAN STATE VETERINARY COUNCIL")) {
                        yield parseRsvcPdf(doc);
                    }
                    if (sample.contains("GAZETTE OF INDIA") || sample.contains("VETERINARY COUNCIL OF INDIA")) {
                        yield parseIvprPdf(doc);
                    }
                    throw new CustomException(
                            "Unsupported PDF layout for council " + (code.isEmpty() ? "unknown" : code)
                                    + ". Use a CSV/XLSX file with registrationNo and fullName columns.",
                            HttpStatus.BAD_REQUEST);
                }
            };
        }
    }

    private static List<SyncCandidateRow> parseRsvcPdf(PDDocument doc) throws IOException {
        PDFTextStripper s = new PDFTextStripper();
        s.setSortByPosition(true);
        Map<String, String> unique = new LinkedHashMap<>();
        for (String line : s.getText(doc).split("\\R")) {
            Matcher m = RSVC_ROW.matcher(line);
            if (m.find()) {
                String regNo = m.group(1).trim();
                String name = cleanPdfName(m.group(2));
                if (!regNo.isEmpty() && name.length() >= 2) {
                    unique.putIfAbsent(regNo, name);
                }
            }
        }
        return toCandidateRows(unique, "ELECTORAL_ROLL", "Active");
    }

    private static List<SyncCandidateRow> parseGvcPdf(PDDocument doc) throws IOException {
        PDFTextStripper s = new PDFTextStripper();
        s.setSortByPosition(true);
        String[] lines = s.getText(doc).split("\\R");
        Map<String, String> unique = new LinkedHashMap<>();
        for (int i = 0; i < lines.length; i++) {
            Matcher m = GVC_SR_LINE.matcher(lines[i]);
            if (!m.find()) {
                continue;
            }
            String name = cleanPdfName(m.group(1));
            String regNo = findMatch(GVC_REG, lines[i]);
            if (regNo == null && i > 0) regNo = findMatch(GVC_REG, lines[i - 1]);
            if (regNo == null && i + 1 < lines.length) regNo = findMatch(GVC_REG, lines[i + 1]);
            if (regNo == null && i > 1) regNo = findMatch(GVC_REG, lines[i - 2]);
            if (regNo != null && name.length() >= 2) {
                unique.putIfAbsent(regNo.replaceAll("\\s+", ""), name);
            }
        }
        return toCandidateRows(unique, "ELECTORAL_ROLL", "Active");
    }

    private static List<SyncCandidateRow> parseIvprPdf(PDDocument doc) throws IOException {
        List<String> leftLines = new ArrayList<>();
        int startPage = doc.getNumberOfPages() > 300 ? 296 : 1;
        for (int p = startPage; p <= doc.getNumberOfPages(); p++) {
            TreeMap<Integer, StringBuilder> rows = new TreeMap<>();
            PDFTextStripper s = new PDFTextStripper() {
                @Override
                protected void writeString(String text, List<TextPosition> pos) {
                    for (TextPosition tp : pos) {
                        float x = tp.getXDirAdj();
                        float y = tp.getYDirAdj();
                        if (x >= 280 || y < 55 || y > 790) continue;
                        int rowKey = Math.round(y / 5.0f);
                        rows.computeIfAbsent(rowKey, k -> new StringBuilder()).append(tp.getUnicode());
                    }
                }
            };
            s.setStartPage(p);
            s.setEndPage(p);
            s.getText(doc);
            for (StringBuilder sb : rows.values()) {
                String line = sb.toString().replaceAll("\\s+", " ").trim();
                if (!line.isEmpty()) leftLines.add(line);
            }
        }

        List<List<String>> blocks = new ArrayList<>();
        List<String> current = null;
        int expected = 1;
        for (String line : leftLines) {
            Matcher m = IVPR_SR_START.matcher(line);
            if (m.find()) {
                int sr = Integer.parseInt(m.group(1));
                if (sr >= expected && sr <= expected + 25) {
                    if (current != null) blocks.add(current);
                    current = new ArrayList<>();
                    current.add(line);
                    expected = sr + 1;
                    continue;
                }
            }
            if (current != null && current.size() < 8) {
                current.add(line);
            }
        }
        if (current != null) blocks.add(current);

        Map<String, String> unique = new LinkedHashMap<>();
        for (List<String> block : blocks) {
            String noSpaces = String.join(" ", block).replaceAll("\\s+", "");
            String line0 = block.get(0).replaceFirst("^\\d{1,4}\\s+", "");
            String name = line0
                    .split("\\b(?:S/o|D/o|W/o|C/o|/Late|Late\\s)\\b|\\(|\\d")[0]
                    .replaceAll("(?:A\\s*P\\s*S\\s*V\\s*C|ASMSVC|BVC|BRVC|CGSVC|DVC|GSVC|GujSVC|HPSVC|HVC|JSVC|KSVC|KVC|MPSVC|MSVC|OVC|PSVC|RSVC|SSVC|TNSVC|TSVC|UKVC|UPVC|WBVC|VCI|SVC)[/\\-\\s]*$", "")
                    .replaceAll("\\s+", " ")
                    .replaceAll("[,.;/\\-]+$", "")
                    .trim();
            if (name.length() < 2) continue;

            String regNo = null;
            Matcher cm = IVPR_COUNCIL_REG.matcher(noSpaces);
            if (cm.find()) {
                regNo = cm.group(1).toUpperCase(Locale.ROOT) + "/" + cm.group(2);
            } else {
                Matcher nm = IVPR_NUM_FIRST.matcher(noSpaces);
                if (nm.find()) {
                    regNo = nm.group(2).toUpperCase(Locale.ROOT) + "/" + nm.group(1);
                }
            }
            if (regNo != null) {
                unique.putIfAbsent(regNo, name);
            }
        }
        return toCandidateRows(unique, "IVPR", "Active");
    }

    private static List<SyncCandidateRow> toCandidateRows(
            Map<String, String> unique, String category, String statusRaw) {
        List<SyncCandidateRow> out = new ArrayList<>(unique.size());
        for (Map.Entry<String, String> e : unique.entrySet()) {
            out.add(new SyncCandidateRow(e.getKey(), e.getValue(), category, statusRaw, null, null));
        }
        return out;
    }

    private static String findMatch(Pattern p, String line) {
        Matcher m = p.matcher(line);
        return m.find() ? m.group(1) : null;
    }

    private static String cleanPdfName(String raw) {
        return raw.replaceAll("\\s+", " ").replaceAll("\\.+$", "").trim();
    }

    static List<List<String>> parseCsv(InputStream input) throws IOException {
        List<List<String>> rows = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
            StringBuilder rawLine = new StringBuilder();
            String line;
            boolean inQuotes = false;
            boolean firstLine = true;
            while ((line = reader.readLine()) != null) {
                if (firstLine && !line.isEmpty() && line.charAt(0) == '\uFEFF') {
                    line = line.substring(1);
                }
                firstLine = false;
                if (!rawLine.isEmpty()) {
                    rawLine.append('\n');
                }
                rawLine.append(line);
                inQuotes = updateQuoteState(line, inQuotes);
                if (!inQuotes) {
                    String record = rawLine.toString();
                    rawLine.setLength(0);
                    if (!record.isBlank()) {
                        rows.add(splitCsvRow(record));
                        if (rows.size() > MAX_ROWS + 1) {
                            throw new CustomException("Uploaded file exceeds maximum allowed rows.",
                                    HttpStatus.BAD_REQUEST);
                        }
                    }
                }
            }
            if (!rawLine.isEmpty()) {
                if (inQuotes) {
                    throw new CustomException("Malformed CSV: unterminated quoted field.", HttpStatus.BAD_REQUEST);
                }
                rows.add(splitCsvRow(rawLine.toString()));
            }
        }
        return rows;
    }

    private static boolean updateQuoteState(String line, boolean inQuotes) {
        boolean state = inQuotes;
        for (int i = 0; i < line.length(); i++) {
            if (line.charAt(i) == '"') {
                if (state && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    i++;
                } else {
                    state = !state;
                }
            }
        }
        return state;
    }

    private static List<String> splitCsvRow(String record) {
        List<String> fields = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < record.length(); i++) {
            char c = record.charAt(i);
            if (c == '"') {
                if (inQuotes && i + 1 < record.length() && record.charAt(i + 1) == '"') {
                    current.append('"');
                    i++;
                } else {
                    inQuotes = !inQuotes;
                }
            } else if (c == ',' && !inQuotes) {
                fields.add(current.toString());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        fields.add(current.toString());
        return fields;
    }

    static List<List<String>> parseXlsx(InputStream input) throws IOException, XMLStreamException {
        byte[] sharedStringsXml = null;
        byte[] sheetXml = null;
        String firstSheetName = null;
        long totalRead = 0L;

        try (ZipInputStream zip = new ZipInputStream(input, StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                String name = entry.getName().replace('\\', '/');
                if ("xl/sharedStrings.xml".equalsIgnoreCase(name)) {
                    byte[] bytes = readZipEntryBounded(zip, MAX_UNCOMPRESSED_XML_BYTES - totalRead);
                    totalRead += bytes.length;
                    sharedStringsXml = bytes;
                } else if (name.toLowerCase(Locale.ROOT).startsWith("xl/worksheets/sheet")
                        && name.toLowerCase(Locale.ROOT).endsWith(".xml")) {
                    if (firstSheetName == null || name.compareToIgnoreCase(firstSheetName) < 0) {
                        byte[] bytes = readZipEntryBounded(zip, MAX_UNCOMPRESSED_XML_BYTES - totalRead);
                        totalRead += bytes.length;
                        sheetXml = bytes;
                        firstSheetName = name;
                    }
                }
                zip.closeEntry();
            }
        }

        if (sheetXml == null) {
            throw new CustomException("Invalid .xlsx file: no worksheet found.", HttpStatus.BAD_REQUEST);
        }
        List<String> sharedStrings = sharedStringsXml == null ? List.of() : readSharedStrings(sharedStringsXml);
        return readWorksheetRows(sheetXml, sharedStrings);
    }

    private static byte[] readZipEntryBounded(ZipInputStream zip, long remainingLimit) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        long total = 0L;
        int n;
        while ((n = zip.read(buf)) != -1) {
            total += n;
            if (total > remainingLimit) {
                throw new CustomException("Uploaded .xlsx file exceeds safe uncompressed size limit.",
                        HttpStatus.BAD_REQUEST);
            }
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    private static XMLInputFactory safeXmlFactory() {
        XMLInputFactory factory = XMLInputFactory.newInstance();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        return factory;
    }

    private static List<String> readSharedStrings(byte[] xmlBytes) throws XMLStreamException {
        List<String> strings = new ArrayList<>();
        XMLStreamReader reader = safeXmlFactory().createXMLStreamReader(new ByteArrayInputStream(xmlBytes));
        try {
            boolean inSi = false;
            boolean inT = false;
            StringBuilder current = new StringBuilder();
            while (reader.hasNext()) {
                int ev = reader.next();
                if (ev == XMLStreamConstants.START_ELEMENT) {
                    String local = reader.getLocalName();
                    if ("si".equals(local)) {
                        inSi = true;
                        current.setLength(0);
                    } else if (inSi && "t".equals(local)) {
                        inT = true;
                    }
                } else if (ev == XMLStreamConstants.CHARACTERS && inSi && inT) {
                    current.append(reader.getText());
                } else if (ev == XMLStreamConstants.END_ELEMENT) {
                    String local = reader.getLocalName();
                    if ("t".equals(local)) {
                        inT = false;
                    } else if ("si".equals(local)) {
                        strings.add(current.toString());
                        inSi = false;
                    }
                }
            }
        } finally {
            reader.close();
        }
        return strings;
    }

    private static List<List<String>> readWorksheetRows(byte[] xmlBytes, List<String> sharedStrings)
            throws XMLStreamException {
        List<List<String>> rows = new ArrayList<>();
        XMLStreamReader reader = safeXmlFactory().createXMLStreamReader(new ByteArrayInputStream(xmlBytes));
        try {
            List<String> currentRow = null;
            int cellCol = -1;
            String cellType = null;
            boolean inValue = false;
            boolean inInlineT = false;
            StringBuilder cellBuf = new StringBuilder();

            while (reader.hasNext()) {
                int ev = reader.next();
                if (ev == XMLStreamConstants.START_ELEMENT) {
                    String local = reader.getLocalName();
                    if ("row".equals(local)) {
                        currentRow = new ArrayList<>();
                    } else if ("c".equals(local) && currentRow != null) {
                        cellType = reader.getAttributeValue(null, "t");
                        String ref = reader.getAttributeValue(null, "r");
                        cellCol = ref == null ? currentRow.size() : columnIndexFromRef(ref);
                        cellBuf.setLength(0);
                    } else if ("v".equals(local)) {
                        inValue = true;
                    } else if ("t".equals(local) && "inlineStr".equals(cellType)) {
                        inInlineT = true;
                    }
                } else if (ev == XMLStreamConstants.CHARACTERS && (inValue || inInlineT)) {
                    cellBuf.append(reader.getText());
                } else if (ev == XMLStreamConstants.END_ELEMENT) {
                    String local = reader.getLocalName();
                    if ("v".equals(local)) {
                        inValue = false;
                    } else if ("t".equals(local)) {
                        inInlineT = false;
                    } else if ("c".equals(local) && currentRow != null) {
                        String val = resolveCellValue(cellType, cellBuf.toString(), sharedStrings);
                        while (currentRow.size() < cellCol) {
                            currentRow.add("");
                        }
                        if (cellCol == currentRow.size()) {
                            currentRow.add(val);
                        } else if (cellCol >= 0) {
                            currentRow.set(cellCol, val);
                        }
                        cellType = null;
                        cellCol = -1;
                    } else if ("row".equals(local) && currentRow != null) {
                        if (currentRow.stream().anyMatch(v -> v != null && !v.isBlank())) {
                            rows.add(currentRow);
                            if (rows.size() > MAX_ROWS + 1) {
                                throw new CustomException("Uploaded file exceeds maximum allowed rows.",
                                        HttpStatus.BAD_REQUEST);
                            }
                        }
                        currentRow = null;
                    }
                }
            }
        } finally {
            reader.close();
        }
        return rows;
    }

    private static String resolveCellValue(String type, String raw, List<String> sharedStrings) {
        if ("s".equals(type)) {
            try {
                int idx = Integer.parseInt(raw.trim());
                return idx >= 0 && idx < sharedStrings.size() ? sharedStrings.get(idx) : "";
            } catch (NumberFormatException e) {
                return "";
            }
        }
        return raw == null ? "" : raw;
    }

    private static int columnIndexFromRef(String ref) {
        int col = 0;
        for (int i = 0; i < ref.length(); i++) {
            char c = ref.charAt(i);
            if (Character.isLetter(c)) {
                col = col * 26 + (Character.toUpperCase(c) - 'A' + 1);
            } else {
                break;
            }
        }
        return col > 0 ? col - 1 : 0;
    }

    private static List<SyncCandidateRow> mapRows(List<List<String>> rows) {
        if (rows.isEmpty()) {
            throw new CustomException("Uploaded file contains no header row.", HttpStatus.BAD_REQUEST);
        }
        List<String> header = rows.get(0);
        Map<String, Integer> headerIdx = new HashMap<>();
        for (int i = 0; i < header.size(); i++) {
            String key = normalizeHeader(header.get(i));
            if (!key.isEmpty()) {
                headerIdx.putIfAbsent(key, i);
            }
        }
        int regIdx = findColumn(headerIdx, REG_NO_HEADERS);
        int nameIdx = findColumn(headerIdx, NAME_HEADERS);
        if (regIdx < 0 || nameIdx < 0) {
            throw new CustomException(
                    "Uploaded file must include registration number and registered name columns (e.g. registrationNo, fullName).",
                    HttpStatus.BAD_REQUEST);
        }
        int catIdx = findColumn(headerIdx, CATEGORY_HEADERS);
        int statusIdx = findColumn(headerIdx, STATUS_HEADERS);
        int idIdx = findColumn(headerIdx, SOURCE_ID_HEADERS);

        List<SyncCandidateRow> result = new ArrayList<>(Math.max(0, rows.size() - 1));
        for (int r = 1; r < rows.size(); r++) {
            List<String> row = rows.get(r);
            String regNo = cell(row, regIdx);
            String name = cell(row, nameIdx);
            String category = cell(row, catIdx);
            String statusRaw = cell(row, statusIdx);
            String sourceId = cell(row, idIdx);
            OfficialStatus statusOverride = (category != null
                    && category.trim().equalsIgnoreCase("PROVISIONAL"))
                    ? OfficialStatus.PROVISIONAL
                    : null;
            result.add(new SyncCandidateRow(regNo, name, category, statusRaw, statusOverride, sourceId));
        }
        return result;
    }

    private static String normalizeHeader(String header) {
        if (header == null) {
            return "";
        }
        return header.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private static int findColumn(Map<String, Integer> headerIdx, Set<String> candidates) {
        for (String candidate : candidates) {
            Integer idx = headerIdx.get(candidate);
            if (idx != null) {
                return idx;
            }
        }
        return -1;
    }

    private static String cell(List<String> row, int idx) {
        if (idx < 0 || idx >= row.size()) {
            return null;
        }
        String value = row.get(idx);
        return value == null ? null : value.trim();
    }
}
