package com.otog.service;

import com.otog.exception.InvalidAmountException;
import com.otog.exception.OtogException;
import com.otog.exception.WalletException;
import com.otog.model.TransactionStatus;
import com.otog.model.TransactionType;
import com.otog.util.MoneyUtil;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Concrete Bridge Implementor reading and writing masked pipe-delimited OTOG statements
 * ({@code OTOG-STATEMENT-V1}) and transaction receipts ({@code OTOG-RECEIPT-V1}).
 */
public class PipeTextDocumentFormat implements DocumentFormat {

    public static final String STATEMENT_HEADER = "OTOG-STATEMENT-V1";
    public static final String RECEIPT_HEADER = "OTOG-RECEIPT-V1";
    private static final String TRANSACTIONS_MARKER = "---TRANSACTIONS---";
    private static final String RECEIPT_MARKER = "---RECEIPT---";
    static final Set<String> ALLOWED_STATEMENT_KEYS = Set.of(
            "EXPORTED_AT", "OWNER", "WALLET_ID", "CURRENCY", "BALANCE", "COUNT", "CHECKSUM"
    );
    private static final Set<String> ALLOWED_RECEIPT_KEYS = Set.of(
            "REF", "SOURCE_WALLET", "DEST_WALLET", "CHECKSUM"
    );
    static final Set<String> ALLOWED_DIRECTIONS = Set.of("IN", "OUT");

    @Override
    public String getFileExtension() {
        return "txt";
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
        String exportedAt = sanitizeField(data.exportedAt());
        String maskedOwner = sanitizeField(data.maskedOwner());
        String maskedWalletId = sanitizeField(data.maskedWalletId());
        String currency = sanitizeField(data.currency());

        List<StatementFileService.StatementEntry> sanitizedEntries = new ArrayList<>(data.entries().size());
        for (StatementFileService.StatementEntry entry : data.entries()) {
            sanitizedEntries.add(new StatementFileService.StatementEntry(
                    sanitizeField(entry.getTimestamp()),
                    sanitizeField(entry.getReferenceNumber()),
                    entry.getType(),
                    sanitizeField(entry.getDirection()),
                    entry.getAmount(),
                    entry.getFee(),
                    entry.getStatus(),
                    sanitizeField(entry.getProviderReference()),
                    sanitizeField(entry.getDescription())
            ));
        }

        String checksum = StatementFileService.computeStatementChecksum(
                STATEMENT_HEADER, exportedAt, maskedOwner, maskedWalletId, currency, data.balance(), sanitizedEntries);

        writer.write(STATEMENT_HEADER);
        writer.newLine();
        writer.write("EXPORTED_AT=" + exportedAt);
        writer.newLine();
        writer.write("OWNER=" + maskedOwner);
        writer.newLine();
        writer.write("WALLET_ID=" + maskedWalletId);
        writer.newLine();
        writer.write("CURRENCY=" + currency);
        writer.newLine();
        writer.write("BALANCE=" + formatPlain(data.balance()));
        writer.newLine();
        writer.write("COUNT=" + sanitizedEntries.size());
        writer.newLine();
        writer.write("CHECKSUM=" + checksum);
        writer.newLine();
        writer.write(TRANSACTIONS_MARKER);
        writer.newLine();

        for (StatementFileService.StatementEntry entry : sanitizedEntries) {
            String row = String.join("|",
                    entry.getTimestamp(),
                    entry.getReferenceNumber(),
                    entry.getType().name(),
                    entry.getDirection(),
                    formatPlain(entry.getAmount()),
                    formatPlain(entry.getFee()),
                    entry.getStatus().name(),
                    entry.getProviderReference(),
                    entry.getDescription()
            );
            writer.write("TXN|" + row);
            writer.newLine();
        }
    }

    @Override
    public StatementFileService.LoadedStatement readStatement(BufferedReader reader) throws IOException {
        String firstLine = reader.readLine();
        if (firstLine == null || !STATEMENT_HEADER.equals(firstLine.trim())) {
            throw new WalletException("Invalid or unsupported statement file header.");
        }

        Map<String, String> metadata = new LinkedHashMap<>();
        List<StatementFileService.StatementEntry> entries = new ArrayList<>();
        boolean inTransactions = false;

        String line;
        while ((line = reader.readLine()) != null) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            if (TRANSACTIONS_MARKER.equals(trimmed)) {
                if (inTransactions) {
                    throw new WalletException("Duplicate ---TRANSACTIONS--- marker in statement file.");
                }
                inTransactions = true;
                continue;
            }
            if (!inTransactions) {
                int eq = trimmed.indexOf('=');
                if (eq <= 0) {
                    throw new WalletException("Malformed metadata line in statement file: " + trimmed);
                }
                String key = trimmed.substring(0, eq).trim();
                String value = trimmed.substring(eq + 1).trim();
                if (!ALLOWED_STATEMENT_KEYS.contains(key)) {
                    throw new WalletException("Unsupported metadata key in statement file: " + key);
                }
                if (metadata.containsKey(key)) {
                    throw new WalletException("Duplicate metadata key in statement file: " + key);
                }
                metadata.put(key, value);
            } else {
                if (!trimmed.startsWith("TXN|")) {
                    throw new WalletException("Malformed transaction row in statement file: " + trimmed);
                }
                String[] parts = trimmed.split("\\|", -1);
                if (parts.length != 10) {
                    throw new WalletException("Invalid transaction column count in statement row: " + trimmed);
                }
                entries.add(parseValidatedEntry(
                        parts[1], parts[2], parts[3], parts[4], parts[5], parts[6], parts[7], parts[8], parts[9]));
            }
        }

        if (!inTransactions) {
            throw new WalletException("Statement file is missing ---TRANSACTIONS--- section marker.");
        }

        return buildValidatedStatement(STATEMENT_HEADER, metadata, entries);
    }

    @Override
    public void writeReceipt(ReceiptData data, BufferedWriter writer) throws IOException {
        String ref = sanitizeField(data.referenceNumber());
        String src = sanitizeField(data.maskedSourceWallet());
        String dst = sanitizeField(data.maskedTargetWallet());
        String body = StatementFileService.normalizeReceiptBody(data.receiptBody());
        String checksum = StatementFileService.computeReceiptChecksum(RECEIPT_HEADER, ref, src, dst, body);

        writer.write(RECEIPT_HEADER);
        writer.newLine();
        writer.write("REF=" + ref);
        writer.newLine();
        writer.write("SOURCE_WALLET=" + src);
        writer.newLine();
        writer.write("DEST_WALLET=" + dst);
        writer.newLine();
        writer.write("CHECKSUM=" + checksum);
        writer.newLine();
        writer.write(RECEIPT_MARKER);
        writer.newLine();
        writer.write(body);
        writer.newLine();
    }

    @Override
    public String readReceipt(BufferedReader reader) throws IOException {
        String firstLine = reader.readLine();
        if (firstLine == null || !RECEIPT_HEADER.equals(firstLine.trim())) {
            throw new WalletException("Invalid or unsupported receipt file header.");
        }
        Map<String, String> metadata = new LinkedHashMap<>();
        StringBuilder content = new StringBuilder();
        String line;
        boolean inReceiptBody = false;
        while ((line = reader.readLine()) != null) {
            if (!inReceiptBody) {
                String trimmed = line.trim();
                if (trimmed.isEmpty()) {
                    continue;
                }
                if (RECEIPT_MARKER.equals(trimmed)) {
                    inReceiptBody = true;
                    continue;
                }
                int eq = trimmed.indexOf('=');
                if (eq <= 0) {
                    throw new WalletException("Malformed metadata line in receipt file: " + trimmed);
                }
                String key = trimmed.substring(0, eq).trim();
                String value = trimmed.substring(eq + 1).trim();
                if (!ALLOWED_RECEIPT_KEYS.contains(key)) {
                    throw new WalletException("Unsupported metadata key in receipt file: " + key);
                }
                if (metadata.containsKey(key)) {
                    throw new WalletException("Duplicate metadata key in receipt file: " + key);
                }
                metadata.put(key, value);
            } else {
                if (content.length() > 0) {
                    content.append("\n");
                }
                content.append(line);
            }
        }
        if (!inReceiptBody) {
            throw new WalletException("Receipt file is missing ---RECEIPT--- section marker.");
        }
        String body = StatementFileService.normalizeReceiptBody(content.toString());
        if (body.isEmpty()) {
            throw new OtogException("Receipt file contains no receipt body.");
        }
        String ref = requireNonBlankMetadata(metadata, "REF", "Receipt");
        String src = requireNonBlankMetadata(metadata, "SOURCE_WALLET", "Receipt");
        String dst = requireNonBlankMetadata(metadata, "DEST_WALLET", "Receipt");
        String checksum = requireNonBlankMetadata(metadata, "CHECKSUM", "Receipt");
        String expectedChecksum = StatementFileService.computeReceiptChecksum(RECEIPT_HEADER, ref, src, dst, body);
        if (!StatementFileService.checksumMatches(expectedChecksum, checksum)) {
            throw new WalletException("Receipt file integrity check failed: file appears tampered or corrupted.");
        }
        return body;
    }

    static StatementFileService.StatementEntry parseValidatedEntry(String timestamp,
                                                                    String referenceNumber,
                                                                    String typeText,
                                                                    String direction,
                                                                    String amountText,
                                                                    String feeText,
                                                                    String statusText,
                                                                    String providerReference,
                                                                    String description) {
        if (referenceNumber == null || referenceNumber.trim().isEmpty()) {
            throw new WalletException("Statement transaction row is missing a reference number.");
        }
        String trimmedDirection = direction != null ? direction.trim() : "";
        if (!ALLOWED_DIRECTIONS.contains(trimmedDirection)) {
            throw new WalletException("Invalid transaction direction in statement file: " + direction);
        }
        try {
            return new StatementFileService.StatementEntry(
                    timestamp,
                    referenceNumber,
                    TransactionType.valueOf(typeText != null ? typeText.trim() : ""),
                    trimmedDirection,
                    new BigDecimal(amountText != null ? amountText.trim() : ""),
                    new BigDecimal(feeText != null ? feeText.trim() : ""),
                    TransactionStatus.valueOf(statusText != null ? statusText.trim() : ""),
                    providerReference,
                    description
            );
        } catch (IllegalArgumentException ex) {
            throw new InvalidAmountException("Corrupted transaction entry in statement file: " + ex.getMessage());
        }
    }

    static StatementFileService.LoadedStatement buildValidatedStatement(String header,
                                                                      Map<String, String> metadata,
                                                                      List<StatementFileService.StatementEntry> entries) {
        String exportedAt = requireNonBlankMetadata(metadata, "EXPORTED_AT", "Statement");
        String owner = requireNonBlankMetadata(metadata, "OWNER", "Statement");
        String walletId = requireNonBlankMetadata(metadata, "WALLET_ID", "Statement");
        String currency = requireNonBlankMetadata(metadata, "CURRENCY", "Statement");
        String balanceText = requireNonBlankMetadata(metadata, "BALANCE", "Statement");
        String expectedCountText = requireNonBlankMetadata(metadata, "COUNT", "Statement");
        String checksum = requireNonBlankMetadata(metadata, "CHECKSUM", "Statement");

        BigDecimal balance;
        try {
            balance = MoneyUtil.validateNonNegativeAmount(new BigDecimal(balanceText));
        } catch (NumberFormatException ex) {
            throw new InvalidAmountException("Invalid balance value in statement file: " + balanceText);
        }

        int expectedCount;
        try {
            expectedCount = Integer.parseInt(expectedCountText);
        } catch (NumberFormatException ex) {
            throw new WalletException("Invalid COUNT metadata in statement file: " + expectedCountText, ex);
        }
        if (expectedCount < 0 || expectedCount != entries.size()) {
            throw new WalletException("Statement transaction count mismatch: expected "
                    + expectedCount + " but loaded " + entries.size());
        }

        String expectedChecksum = StatementFileService.computeStatementChecksum(
                header, exportedAt, owner, walletId, currency, balance, entries);
        if (!StatementFileService.checksumMatches(expectedChecksum, checksum)) {
            throw new WalletException("Statement file integrity check failed: file appears tampered or corrupted.");
        }

        return new StatementFileService.LoadedStatement(header, exportedAt, owner, walletId, currency, balance, entries);
    }

    static String requireNonBlankMetadata(Map<String, String> metadata, String key, String fileLabel) {
        String val = metadata.get(key);
        if (val == null || val.trim().isEmpty()) {
            throw new WalletException(fileLabel + " file is missing required " + key + " metadata.");
        }
        return val.trim();
    }

    static String formatPlain(BigDecimal amount) {
        if (amount == null) {
            return "0.00";
        }
        return amount.setScale(MoneyUtil.DEFAULT_SCALE, MoneyUtil.DEFAULT_ROUNDING).toPlainString();
    }

    static String sanitizeField(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace("|", "/").replace("\r", " ").replace("\n", " ").trim();
    }
}
