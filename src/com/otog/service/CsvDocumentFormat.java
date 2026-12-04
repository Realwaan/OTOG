package com.otog.service;

import com.otog.exception.OtogException;
import com.otog.exception.WalletException;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Concrete Bridge Implementor reading and writing masked RFC-4180 CSV statements
 * ({@code OTOG-STATEMENT-CSV-V1}) and receipts ({@code OTOG-RECEIPT-CSV-V1}).
 */
public class CsvDocumentFormat implements DocumentFormat {

    public static final String STATEMENT_HEADER = "OTOG-STATEMENT-CSV-V1";
    public static final String RECEIPT_HEADER = "OTOG-RECEIPT-CSV-V1";
    private static final List<String> STATEMENT_COLUMN_HEADERS = List.of(
            "timestamp", "reference_number", "type", "direction",
            "amount", "fee", "status", "provider_reference", "description"
    );
    private static final String COLUMN_HEADER = String.join(",", STATEMENT_COLUMN_HEADERS);
    private static final Set<String> ALLOWED_RECEIPT_KEYS = Set.of(
            "REF", "SOURCE_WALLET", "DEST_WALLET", "CHECKSUM", "RECEIPT_BODY"
    );

    @Override
    public String getFileExtension() {
        return "csv";
    }

    @Override
    public String getStatementHeader() {
        return STATEMENT_HEADER;
    }

    @Override
    public String getReceiptHeader() {
        return RECEIPT_HEADER;
    }

    @Override
    public void writeStatement(StatementData data, BufferedWriter writer) throws IOException {
        String exportedAt = trimOrEmpty(data.exportedAt());
        String maskedOwner = trimOrEmpty(data.maskedOwner());
        String maskedWalletId = trimOrEmpty(data.maskedWalletId());
        String currency = trimOrEmpty(data.currency());

        List<StatementFileService.StatementEntry> normalizedEntries = new ArrayList<>(data.entries().size());
        for (StatementFileService.StatementEntry entry : data.entries()) {
            normalizedEntries.add(new StatementFileService.StatementEntry(
                    StatementFileService.normalizeNewlines(entry.getTimestamp()),
                    StatementFileService.normalizeNewlines(entry.getReferenceNumber()),
                    entry.getType(),
                    StatementFileService.normalizeNewlines(entry.getDirection()),
                    entry.getAmount(),
                    entry.getFee(),
                    entry.getStatus(),
                    StatementFileService.normalizeNewlines(entry.getProviderReference()),
                    StatementFileService.normalizeNewlines(entry.getDescription())
            ));
        }

        String checksum = StatementFileService.computeStatementChecksum(
                STATEMENT_HEADER, exportedAt, maskedOwner, maskedWalletId, currency, data.balance(), normalizedEntries);

        writer.write(STATEMENT_HEADER);
        writer.newLine();
        writer.write(csvRow("EXPORTED_AT", exportedAt));
        writer.newLine();
        writer.write(csvRow("OWNER", maskedOwner));
        writer.newLine();
        writer.write(csvRow("WALLET_ID", maskedWalletId));
        writer.newLine();
        writer.write(csvRow("CURRENCY", currency));
        writer.newLine();
        writer.write(csvRow("BALANCE", PipeTextDocumentFormat.formatPlain(data.balance())));
        writer.newLine();
        writer.write(csvRow("COUNT", Integer.toString(normalizedEntries.size())));
        writer.newLine();
        writer.write(csvRow("CHECKSUM", checksum));
        writer.newLine();
        writer.write(COLUMN_HEADER);
        writer.newLine();

        for (StatementFileService.StatementEntry entry : normalizedEntries) {
            writer.write(csvRow(
                    entry.getTimestamp(),
                    entry.getReferenceNumber(),
                    entry.getType().name(),
                    entry.getDirection(),
                    PipeTextDocumentFormat.formatPlain(entry.getAmount()),
                    PipeTextDocumentFormat.formatPlain(entry.getFee()),
                    entry.getStatus().name(),
                    entry.getProviderReference(),
                    entry.getDescription()
            ));
            writer.newLine();
        }
    }

    @Override
    public StatementFileService.LoadedStatement readStatement(BufferedReader reader) throws IOException {
        String firstLine = reader.readLine();
        if (firstLine == null || !STATEMENT_HEADER.equals(firstLine.trim())) {
            throw new WalletException("Invalid or unsupported CSV statement file header.");
        }

        Map<String, String> metadata = new LinkedHashMap<>();
        List<StatementFileService.StatementEntry> entries = new ArrayList<>();
        boolean inRows = false;

        List<String> cols;
        while ((cols = readCsvRecord(reader)) != null) {
            if (!inRows && cols.equals(STATEMENT_COLUMN_HEADERS)) {
                inRows = true;
                continue;
            }
            if (!inRows) {
                if (cols.size() != 2) {
                    throw new WalletException("Malformed CSV metadata line: expected 2 columns.");
                }
                String key = cols.get(0).trim();
                String value = cols.get(1).trim();
                if (!PipeTextDocumentFormat.ALLOWED_STATEMENT_KEYS.contains(key)) {
                    throw new WalletException("Unsupported metadata key in CSV statement file: " + key);
                }
                if (metadata.containsKey(key)) {
                    throw new WalletException("Duplicate metadata key in CSV statement file: " + key);
                }
                metadata.put(key, value);
            } else {
                if (cols.size() != 9) {
                    throw new WalletException("Invalid CSV transaction column count: expected 9 but found " + cols.size());
                }
                entries.add(PipeTextDocumentFormat.parseValidatedEntry(
                        cols.get(0), cols.get(1), cols.get(2), cols.get(3),
                        cols.get(4), cols.get(5), cols.get(6), cols.get(7), cols.get(8)));
            }
        }

        if (!inRows) {
            throw new WalletException("CSV statement file is missing transaction column header.");
        }

        return PipeTextDocumentFormat.buildValidatedStatement(STATEMENT_HEADER, metadata, entries);
    }

    @Override
    public void writeReceipt(ReceiptData data, BufferedWriter writer) throws IOException {
        String ref = trimOrEmpty(data.referenceNumber());
        String src = trimOrEmpty(data.maskedSourceWallet());
        String dst = trimOrEmpty(data.maskedTargetWallet());
        String body = StatementFileService.normalizeReceiptBody(data.receiptBody());
        String checksum = StatementFileService.computeReceiptChecksum(RECEIPT_HEADER, ref, src, dst, body);

        writer.write(RECEIPT_HEADER);
        writer.newLine();
        writer.write("field,value");
        writer.newLine();
        writer.write(csvRow("REF", ref));
        writer.newLine();
        writer.write(csvRow("SOURCE_WALLET", src));
        writer.newLine();
        writer.write(csvRow("DEST_WALLET", dst));
        writer.newLine();
        writer.write(csvRow("CHECKSUM", checksum));
        writer.newLine();
        writer.write(csvRow("RECEIPT_BODY", body));
        writer.newLine();
    }

    @Override
    public String readReceipt(BufferedReader reader) throws IOException {
        String firstLine = reader.readLine();
        if (firstLine == null || !RECEIPT_HEADER.equals(firstLine.trim())) {
            throw new WalletException("Invalid or unsupported CSV receipt file header.");
        }
        List<String> headerCols = readCsvRecord(reader);
        if (headerCols == null || !List.of("field", "value").equals(headerCols)) {
            throw new WalletException("CSV receipt file is missing expected 'field,value' header.");
        }

        Map<String, String> fields = new LinkedHashMap<>();
        List<String> cols;
        while ((cols = readCsvRecord(reader)) != null) {
            if (cols.size() != 2) {
                throw new WalletException("Malformed CSV receipt row: expected 2 columns.");
            }
            String key = cols.get(0).trim();
            if (!ALLOWED_RECEIPT_KEYS.contains(key)) {
                throw new WalletException("Unsupported field in CSV receipt file: " + key);
            }
            if (fields.containsKey(key)) {
                throw new WalletException("Duplicate field in CSV receipt file: " + key);
            }
            String value = "RECEIPT_BODY".equals(key)
                    ? StatementFileService.normalizeReceiptBody(cols.get(1))
                    : cols.get(1).trim();
            fields.put(key, value);
        }

        String body = fields.get("RECEIPT_BODY");
        if (body == null || body.isEmpty()) {
            throw new OtogException("CSV receipt file contains no receipt body.");
        }
        String ref = PipeTextDocumentFormat.requireNonBlankMetadata(fields, "REF", "CSV receipt");
        String src = PipeTextDocumentFormat.requireNonBlankMetadata(fields, "SOURCE_WALLET", "CSV receipt");
        String dst = PipeTextDocumentFormat.requireNonBlankMetadata(fields, "DEST_WALLET", "CSV receipt");
        String checksum = PipeTextDocumentFormat.requireNonBlankMetadata(fields, "CHECKSUM", "CSV receipt");
        String expectedChecksum = StatementFileService.computeReceiptChecksum(RECEIPT_HEADER, ref, src, dst, body);
        if (!StatementFileService.checksumMatches(expectedChecksum, checksum)) {
            throw new WalletException("CSV receipt file integrity check failed: file appears tampered or corrupted.");
        }
        return body;
    }

    private static String trimOrEmpty(String raw) {
        return raw != null ? raw.trim() : "";
    }

    private static String csvRow(String... values) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < values.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(escapeCsv(values[i]));
        }
        return sb.toString();
    }

    private static String escapeCsv(String raw) {
        if (raw == null) {
            return "\"\"";
        }
        String cleaned = StatementFileService.normalizeNewlines(raw);
        if (cleaned.contains(",") || cleaned.contains("\"") || cleaned.contains("\n")) {
            return "\"" + cleaned.replace("\"", "\"\"") + "\"";
        }
        return cleaned;
    }

    private static List<String> readCsvRecord(BufferedReader reader) throws IOException {
        while (true) {
            List<String> fields = new ArrayList<>();
            StringBuilder current = new StringBuilder();
            boolean inQuotes = false;
            boolean justClosedQuote = false;
            boolean started = false;

            while (true) {
                int c = reader.read();
                if (!started) {
                    if (c == -1) {
                        return null;
                    }
                    if (c == '\r' || c == '\n') {
                        continue;
                    }
                    started = true;
                }

                if (inQuotes) {
                    if (c == -1) {
                        throw new WalletException("Malformed CSV record: unterminated quoted field.");
                    }
                    if (c == '"') {
                        reader.mark(1);
                        int next = reader.read();
                        if (next == '"') {
                            current.append('"');
                        } else {
                            inQuotes = false;
                            justClosedQuote = true;
                            if (next != -1) {
                                reader.reset();
                            }
                        }
                    } else if (c == '\r') {
                        reader.mark(1);
                        int next = reader.read();
                        if (next != '\n' && next != -1) {
                            reader.reset();
                        }
                        current.append('\n');
                    } else {
                        current.append((char) c);
                    }
                } else if (justClosedQuote) {
                    if (c == ',') {
                        fields.add(current.toString());
                        current.setLength(0);
                        justClosedQuote = false;
                    } else if (c == '\r') {
                        reader.mark(1);
                        int next = reader.read();
                        if (next != '\n' && next != -1) {
                            reader.reset();
                        }
                        fields.add(current.toString());
                        break;
                    } else if (c == '\n' || c == -1) {
                        fields.add(current.toString());
                        break;
                    } else {
                        throw new WalletException("Malformed CSV record: unexpected character after closing quote.");
                    }
                } else {
                    if (c == '"') {
                        if (current.length() == 0) {
                            inQuotes = true;
                        } else {
                            throw new WalletException("Malformed CSV record: unexpected quote inside unquoted field.");
                        }
                    } else if (c == ',') {
                        fields.add(current.toString());
                        current.setLength(0);
                    } else if (c == '\r') {
                        reader.mark(1);
                        int next = reader.read();
                        if (next != '\n' && next != -1) {
                            reader.reset();
                        }
                        fields.add(current.toString());
                        break;
                    } else if (c == '\n' || c == -1) {
                        fields.add(current.toString());
                        break;
                    } else {
                        current.append((char) c);
                    }
                }
            }

            if (!(fields.size() == 1 && fields.get(0).trim().isEmpty())) {
                return fields;
            }
        }
    }
}
