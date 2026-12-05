package com.otog.service;

import com.otog.exception.WalletException;
import com.otog.model.ReceiptBuilder;
import com.otog.model.Transaction;
import com.otog.model.TransactionStatus;
import com.otog.model.TransactionType;
import com.otog.model.User;
import com.otog.model.Wallet;
import com.otog.util.MoneyUtil;
import com.otog.util.OtogConfig;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Provides file-handling capabilities (CSIT227 File Handling: store and load data)
 * via the Structural Bridge pattern ({@link ExportableDocument} + {@link DocumentFormat}),
 * supporting both masked pipe-delimited text ({@code .txt}) and CSV ({@code .csv}) formats
 * using {@code try-with-resources} {@code BufferedWriter} and {@code BufferedReader} streams.
 */
public class StatementFileService {

    public static final String STATEMENT_HEADER = PipeTextDocumentFormat.STATEMENT_HEADER;
    public static final String RECEIPT_HEADER = PipeTextDocumentFormat.RECEIPT_HEADER;
    private static final Pattern RAW_MOBILE_PATTERN = Pattern.compile("(?<![A-Za-z0-9])(?:\\+?63|0)9\\d{9}(?!\\d)");
    private static final Pattern RAW_ID_PATTERN = Pattern.compile("\\b(?:WLT|USR)-[A-Za-z0-9-]+\\b");
    private static final Pattern SHA256_HEX_PATTERN = Pattern.compile("^[0-9a-f]{64}$");

    /**
     * Encapsulated immutable record representing a single transaction entry loaded from a statement file.
     */
    public static final class StatementEntry {
        private final String timestamp;
        private final String referenceNumber;
        private final TransactionType type;
        private final String direction;
        private final BigDecimal amount;
        private final BigDecimal fee;
        private final TransactionStatus status;
        private final String providerReference;
        private final String description;

        public StatementEntry(String timestamp,
                              String referenceNumber,
                              TransactionType type,
                              String direction,
                              BigDecimal amount,
                              BigDecimal fee,
                              TransactionStatus status,
                              String providerReference,
                              String description) {
            this.timestamp = timestamp != null ? timestamp : "";
            this.referenceNumber = referenceNumber != null ? referenceNumber : "";
            this.type = type != null ? type : TransactionType.SEND_MONEY;
            this.direction = direction != null ? direction : "N/A";
            this.amount = MoneyUtil.validateNonNegativeAmount(amount != null ? amount : BigDecimal.ZERO);
            this.fee = MoneyUtil.validateNonNegativeAmount(fee != null ? fee : BigDecimal.ZERO);
            this.status = status != null ? status : TransactionStatus.COMPLETED;
            this.providerReference = providerReference != null ? providerReference : "-";
            this.description = description != null ? description : "";
        }

        public String getTimestamp() {
            return timestamp;
        }

        public String getReferenceNumber() {
            return referenceNumber;
        }

        public TransactionType getType() {
            return type;
        }

        public String getDirection() {
            return direction;
        }

        public BigDecimal getAmount() {
            return amount;
        }

        public BigDecimal getFee() {
            return fee;
        }

        public TransactionStatus getStatus() {
            return status;
        }

        public String getProviderReference() {
            return providerReference;
        }

        public String getDescription() {
            return description;
        }
    }

    /**
     * Encapsulated immutable model representing a wallet statement loaded from disk.
     */
    public static final class LoadedStatement {
        private final String version;
        private final String exportedAt;
        private final String maskedOwner;
        private final String maskedWalletId;
        private final String currency;
        private final BigDecimal balance;
        private final List<StatementEntry> entries;

        public LoadedStatement(String version,
                               String exportedAt,
                               String maskedOwner,
                               String maskedWalletId,
                               String currency,
                               BigDecimal balance,
                               List<StatementEntry> entries) {
            this.version = version;
            this.exportedAt = exportedAt;
            this.maskedOwner = maskedOwner;
            this.maskedWalletId = maskedWalletId;
            this.currency = currency;
            this.balance = MoneyUtil.validateNonNegativeAmount(balance);
            this.entries = Collections.unmodifiableList(new ArrayList<>(entries));
        }

        public String getVersion() {
            return version;
        }

        public String getExportedAt() {
            return exportedAt;
        }

        public String getMaskedOwner() {
            return maskedOwner;
        }

        public String getMaskedWalletId() {
            return maskedWalletId;
        }

        public String getCurrency() {
            return currency;
        }

        public BigDecimal getBalance() {
            return balance;
        }

        public List<StatementEntry> getEntries() {
            return entries;
        }

        public String toDisplaySummary() {
            StringBuilder sb = new StringBuilder();
            sb.append("==================================================\n");
            sb.append("         OTOG E-WALLET LOADED STATEMENT           \n");
            sb.append("==================================================\n");
            sb.append("Format       : ").append(version).append("\n");
            sb.append("Exported At  : ").append(exportedAt).append("\n");
            sb.append("Account Owner: ").append(maskedOwner).append("\n");
            sb.append("Wallet ID    : ").append(maskedWalletId).append("\n");
            sb.append("Balance      : ").append(MoneyUtil.format(balance, currency)).append("\n");
            sb.append("Transactions : ").append(entries.size()).append("\n");
            sb.append("--------------------------------------------------\n");
            if (entries.isEmpty()) {
                sb.append("(No transactions recorded in this statement)\n");
            } else {
                for (StatementEntry entry : entries) {
                    sb.append(String.format("%s | %-14s | %-12s | %-3s | %10s | Fee %6s | %-9s | %s%n",
                            entry.getTimestamp(),
                            entry.getReferenceNumber(),
                            entry.getType().name(),
                            entry.getDirection(),
                            PipeTextDocumentFormat.formatPlain(entry.getAmount()),
                            PipeTextDocumentFormat.formatPlain(entry.getFee()),
                            entry.getStatus().name(),
                            entry.getDescription()));
                }
            }
            sb.append("==================================================");
            return sb.toString();
        }
    }

    /**
     * Masks private identifiers (wallet IDs, user IDs, mobile numbers) so exported files
     * never expose raw private account identifiers.
     */
    public static String maskIdentifier(String raw) {
        return ReceiptBuilder.maskIdentifier(raw);
    }

    /**
     * Scrubs any embedded raw mobile numbers or wallet/user IDs inside free-form text
     * (such as transaction descriptions or receipt lines).
     */
    public static String maskSensitiveText(String text) {
        if (text == null) {
            return "";
        }
        String scrubbed = replacePatternWithMask(text, RAW_MOBILE_PATTERN);
        return replacePatternWithMask(scrubbed, RAW_ID_PATTERN);
    }

    private static String replacePatternWithMask(String input, Pattern pattern) {
        Matcher matcher = pattern.matcher(input);
        StringBuilder sb = new StringBuilder();
        while (matcher.find()) {
            String token = matcher.group();
            String replacement = token.contains("***") ? token : maskIdentifier(token);
            matcher.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    public static DocumentFormat resolveFormatForPath(Path file) {
        if (file != null && file.getFileName() != null) {
            String lower = file.getFileName().toString().toLowerCase(Locale.ROOT);
            if (lower.endsWith(".csv")) {
                return new CsvDocumentFormat();
            }
        }
        return new PipeTextDocumentFormat();
    }

    /**
     * Stores a masked wallet statement and transaction history to disk using the Bridge format
     * inferred from the target file extension ({@code .csv} or pipe-delimited {@code .txt}).
     */
    public Path exportWalletStatement(User user,
                                      Wallet wallet,
                                      List<Transaction> transactions,
                                      Path targetFile) {
        return exportWalletStatement(user, wallet, transactions, targetFile, resolveFormatForPath(targetFile));
    }

    public Path exportWalletStatement(User user,
                                      Wallet wallet,
                                      List<Transaction> transactions,
                                      Path targetFile,
                                      DocumentFormat format) {
        if (wallet == null) {
            throw new WalletException("Cannot export statement: wallet is required.");
        }
        if (targetFile == null) {
            throw new WalletException("Cannot export statement: target file path is required.");
        }
        DocumentFormat effectiveFormat = format != null ? format : resolveFormatForPath(targetFile);
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern(OtogConfig.getInstance().getTimestampPattern());
        List<Transaction> safeTxns = transactions != null ? transactions : Collections.emptyList();

        String ownerDisplay = user != null
                ? maskSensitiveText(user.getName()) + " (" + maskIdentifier(user.getMobileNumber()) + ")"
                : maskIdentifier(wallet.getUserId());
        String maskedWallet = maskIdentifier(wallet.getWalletId());
        String exportedAt = LocalDateTime.now().format(formatter);

        List<StatementEntry> entries = new ArrayList<>();
        for (Transaction txn : safeTxns) {
            if (txn == null) {
                continue;
            }
            String ts = txn.getCreatedAt() != null
                    ? txn.getCreatedAt().format(formatter)
                    : exportedAt;
            String direction = resolveDirectionForWallet(wallet.getWalletId(), txn);
            String providerRef = txn.getProviderReference() != null && !txn.getProviderReference().trim().isEmpty()
                    ? maskSensitiveText(txn.getProviderReference().trim())
                    : "-";
            String desc = maskSensitiveText(txn.getDescription());
            entries.add(new StatementEntry(
                    ts,
                    txn.getReferenceNumber(),
                    txn.getType(),
                    direction,
                    txn.getAmount(),
                    txn.getFee(),
                    txn.getStatus(),
                    providerRef,
                    desc
            ));
        }

        DocumentFormat.StatementData data = new DocumentFormat.StatementData(
                effectiveFormat.getStatementHeader(),
                exportedAt,
                ownerDisplay,
                maskedWallet,
                wallet.getCurrency(),
                wallet.getBalance(),
                entries
        );
        return new WalletStatementDocument(effectiveFormat).exportTo(data, targetFile);
    }

    /**
     * Loads and validates a saved OTOG wallet statement file from disk using BufferedReader.
     */
    public LoadedStatement importWalletStatement(Path sourceFile) {
        return importWalletStatement(sourceFile, resolveFormatForPath(sourceFile));
    }

    public LoadedStatement importWalletStatement(Path sourceFile, DocumentFormat format) {
        DocumentFormat effectiveFormat = format != null ? format : resolveFormatForPath(sourceFile);
        return new WalletStatementDocument(effectiveFormat).importFrom(sourceFile);
    }

    /**
     * Stores a single transaction receipt to a file using BufferedWriter via the Bridge pattern.
     */
    public Path exportReceipt(Transaction transaction, Path targetFile) {
        return exportReceipt(transaction, targetFile, resolveFormatForPath(targetFile));
    }

    public Path exportReceipt(Transaction transaction, Path targetFile, DocumentFormat format) {
        return exportReceipt(transaction, targetFile, format, transaction == null ? null : transaction.getReceipt());
    }

    public Path exportReceipt(Transaction transaction, Path targetFile, DocumentFormat format, String receiptText) {
        if (transaction == null) {
            throw new WalletException("Cannot export receipt: transaction is required.");
        }
        if (targetFile == null) {
            throw new WalletException("Cannot export receipt: target file path is required.");
        }
        DocumentFormat effectiveFormat = format != null ? format : resolveFormatForPath(targetFile);
        DocumentFormat.ReceiptData data = new DocumentFormat.ReceiptData(
                transaction.getReferenceNumber(),
                maskIdentifier(transaction.getSourceWalletId()),
                maskIdentifier(transaction.getTargetWalletId()),
                maskSensitiveText(receiptText)
        );
        return new TransactionReceiptDocument(effectiveFormat).exportTo(data, targetFile);
    }

    /**
     * Loads and validates a saved transaction receipt file from disk using BufferedReader.
     */
    public String importReceipt(Path sourceFile) {
        return importReceipt(sourceFile, resolveFormatForPath(sourceFile));
    }

    public String importReceipt(Path sourceFile, DocumentFormat format) {
        DocumentFormat effectiveFormat = format != null ? format : resolveFormatForPath(sourceFile);
        return new TransactionReceiptDocument(effectiveFormat).importFrom(sourceFile);
    }

    private static String resolveDirectionForWallet(String walletId, Transaction txn) {
        if (txn.getType() == TransactionType.CASH_IN || txn.getType() == TransactionType.LOAN_DISBURSEMENT
                || txn.getType() == TransactionType.INVESTMENT_REDEEM) {
            return "IN";
        }
        if (txn.getType() == TransactionType.CASH_OUT || txn.getType() == TransactionType.BILL_PAYMENT
                || txn.getType() == TransactionType.LOAN_REPAYMENT || txn.getType() == TransactionType.INVESTMENT_BUY) {
            return "OUT";
        }
        if (walletId != null && walletId.equals(txn.getTargetWalletId())
                && !walletId.equals(txn.getSourceWalletId())) {
            return "IN";
        }
        return "OUT";
    }

    static String computeStatementChecksum(String header,
                                           String exportedAt,
                                           String maskedOwner,
                                           String maskedWalletId,
                                           String currency,
                                           BigDecimal balance,
                                           List<StatementEntry> entries) {
        StringBuilder canonical = new StringBuilder();
        appendCanonicalField(canonical, header);
        appendCanonicalField(canonical, exportedAt);
        appendCanonicalField(canonical, maskedOwner);
        appendCanonicalField(canonical, maskedWalletId);
        appendCanonicalField(canonical, currency);
        appendCanonicalField(canonical, PipeTextDocumentFormat.formatPlain(balance));
        List<StatementEntry> safeEntries = entries != null ? entries : Collections.emptyList();
        appendCanonicalField(canonical, Integer.toString(safeEntries.size()));
        for (StatementEntry entry : safeEntries) {
            appendCanonicalField(canonical, entry.getTimestamp());
            appendCanonicalField(canonical, entry.getReferenceNumber());
            appendCanonicalField(canonical, entry.getType().name());
            appendCanonicalField(canonical, entry.getDirection());
            appendCanonicalField(canonical, PipeTextDocumentFormat.formatPlain(entry.getAmount()));
            appendCanonicalField(canonical, PipeTextDocumentFormat.formatPlain(entry.getFee()));
            appendCanonicalField(canonical, entry.getStatus().name());
            appendCanonicalField(canonical, entry.getProviderReference());
            appendCanonicalField(canonical, normalizeNewlines(entry.getDescription()));
        }
        return sha256Hex(canonical.toString());
    }

    static String computeReceiptChecksum(String header,
                                         String referenceNumber,
                                         String maskedSourceWallet,
                                         String maskedTargetWallet,
                                         String receiptBody) {
        StringBuilder canonical = new StringBuilder();
        appendCanonicalField(canonical, header);
        appendCanonicalField(canonical, referenceNumber);
        appendCanonicalField(canonical, maskedSourceWallet);
        appendCanonicalField(canonical, maskedTargetWallet);
        appendCanonicalField(canonical, normalizeReceiptBody(receiptBody));
        return sha256Hex(canonical.toString());
    }

    static boolean checksumMatches(String expectedHex, String actualHex) {
        if (expectedHex == null || actualHex == null) {
            return false;
        }
        String normalizedExpected = expectedHex.trim().toLowerCase(Locale.ROOT);
        String normalizedActual = actualHex.trim().toLowerCase(Locale.ROOT);
        if (!SHA256_HEX_PATTERN.matcher(normalizedExpected).matches()
                || !SHA256_HEX_PATTERN.matcher(normalizedActual).matches()) {
            return false;
        }
        return MessageDigest.isEqual(
                normalizedExpected.getBytes(StandardCharsets.UTF_8),
                normalizedActual.getBytes(StandardCharsets.UTF_8));
    }

    static String normalizeNewlines(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace("\r\n", "\n").replace("\r", "\n");
    }

    static String normalizeReceiptBody(String raw) {
        String normalized = normalizeNewlines(raw);
        int end = normalized.length();
        while (end > 0 && normalized.charAt(end - 1) == '\n') {
            end--;
        }
        return normalized.substring(0, end);
    }

    private static void appendCanonicalField(StringBuilder sb, String value) {
        String safe = value != null ? value : "";
        sb.append(safe.length()).append(':').append(safe).append('\n');
    }

    private static String sha256Hex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", ex);
        }
    }
}
