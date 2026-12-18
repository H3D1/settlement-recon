package com.h3d1.recon.generator;

import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

import java.io.BufferedWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

@Command(name = "generator", mixinStandardHelpOptions = true)
public class GeneratorApp implements Runnable {
    private static final long ID_NAMESPACE_SIZE = 1L << 32;
    private static final long UNEXPLAINED_FEE_MINOR_UNITS = 25;

    @Option(names = "--n", defaultValue = "100000") int n;
    @Option(names = "--seed", defaultValue = "42") long seed;
    @Option(names = "--out", defaultValue = ".") Path out;
    @Option(names = "--noise", defaultValue = "default") String noise;

    public static void main(String[] args) {
        new CommandLine(new GeneratorApp()).execute(args);
    }

    @Override
    public void run() {
        try {
            Files.createDirectories(out);
            Random random = new Random(seed);
            if (seed < Integer.MIN_VALUE || seed > Integer.MAX_VALUE) {
                throw new IllegalArgumentException(
                        "--seed must fit in a signed 32-bit integer to keep generated IDs unique");
            }
            long idBase = seed * ID_NAMESPACE_SIZE;
            NoiseProfile profile = NoiseProfile.forName(noise);
            Path internal = out.resolve("internal.csv");
            Path bank = out.resolve("bank.csv");
            Path truth = out.resolve("truth.csv");

            try (BufferedWriter internalWriter = Files.newBufferedWriter(internal);
                 BufferedWriter bankWriter = Files.newBufferedWriter(bank);
                 BufferedWriter truthWriter = Files.newBufferedWriter(truth)) {
                internalWriter.write("id,merchant_id,reference,amount,currency,booked_at,kind,settlement_id\n");
                bankWriter.write("id,file_line,merchant_hint,reference_raw,amount,currency,value_date,settlement_id\n");
                truthWriter.write("statement_line_id,internal_txn_id,expected_break\n");

                List<GeneratedTxn> transactions = createTransactions(random, profile, idBase);
                for (GeneratedTxn txn : transactions) {
                    internalWriter.write(txn.csv() + "\n");
                }

                Map<String, List<GeneratedTxn>> settlements = new LinkedHashMap<>();
                List<GeneratedTxn> single = new ArrayList<>();
                for (GeneratedTxn txn : transactions) {
                    if (txn.settlementId() != null) {
                        settlements.computeIfAbsent(txn.settlementId(), key -> new ArrayList<>()).add(txn);
                    } else {
                        single.add(txn);
                    }
                }

                long bankLineId = idBase + 1;
                List<String> duplicateCandidates = new ArrayList<>();
                for (GeneratedTxn txn : single) {
                    if (random.nextDouble() < profile.missingInBank()) {
                        truthWriter.write("," + txn.id() + ",MISSING_IN_BANK\n");
                        continue;
                    }
                    bankLineId = writeSingleLine(
                            bankWriter,
                            truthWriter,
                            random,
                            profile,
                            bankLineId,
                            txn,
                            duplicateCandidates);
                }

                for (List<GeneratedTxn> settlement : settlements.values()) {
                    if (random.nextDouble() < profile.missingInBank()) {
                        for (GeneratedTxn txn : settlement) {
                            truthWriter.write("," + txn.id() + ",MISSING_IN_BANK\n");
                        }
                        continue;
                    }
                    bankLineId = writeSettlementLine(
                            bankWriter,
                            truthWriter,
                            random,
                            profile,
                            bankLineId,
                            settlement,
                            duplicateCandidates);
                }

                int extraCount = (int) Math.round(n * profile.extraInBank());
                for (int i = 0; i < extraCount; i++) {
                    GeneratedTxn extra = transactions.get(random.nextInt(transactions.size()));
                    String duplicateCandidate = extra.merchantId() + ",EXTRA-" + seed + "-" + i + "," +
                            extra.amount() + ",USD," +
                            shiftedValueDate(extra.bookedAt(), random, profile) + ",";
                    bankWriter.write(bankLineId + ",1," + duplicateCandidate + "\n");
                    truthWriter.write(bankLineId + ",,MISSING_INTERNAL\n");
                    duplicateCandidates.add(duplicateCandidate);
                    bankLineId++;
                }

                int duplicateCount = Math.min(
                        (int) Math.round(n * profile.duplicateBank()),
                        duplicateCandidates.size());
                for (int i = 0; i < duplicateCount; i++) {
                    String sourceLine = duplicateCandidates.get(random.nextInt(duplicateCandidates.size()));
                    bankWriter.write(bankLineId + ",1," + sourceLine + "\n");
                    truthWriter.write(bankLineId + ",,DUPLICATE\n");
                    bankLineId++;
                }
            }

            System.out.printf("Generated %d transactions with seed %d, noise %s, in %s%n",
                    n, seed, profile.name(), out.toAbsolutePath());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private List<GeneratedTxn> createTransactions(Random random, NoiseProfile profile, long idBase) {
        List<GeneratedTxn> transactions = new ArrayList<>(n);
        for (int i = 1; i <= n; i++) {
            int merchantId = 1 + random.nextInt(250);
            long amount = 1000L + random.nextInt(500000);
            double kindValue = random.nextDouble();
            String kind;
            if (kindValue < 0.003) {
                kind = "CHARGEBACK";
                amount = -amount;
            } else if (kindValue < 0.033) {
                kind = "REFUND";
                amount = -amount;
            } else {
                kind = "PAYMENT";
            }
            String reference = String.format("P%05dM%012d", merchantId, i);
            LocalDate bookedAt = LocalDate.of(2026, 1, 1).plusDays(random.nextInt(90));
            String settlementId = random.nextDouble() < 0.65
                    ? "SET-" + merchantId + "-" + random.nextInt(500)
                    : null;
            transactions.add(new GeneratedTxn(
                    idBase + i,
                    merchantId,
                    reference,
                    amount,
                    "USD",
                    bookedAt,
                    kind,
                    settlementId));
        }

        return transactions;
    }

    private long writeSingleLine(BufferedWriter bankWriter,
                                 BufferedWriter truthWriter,
                                 Random random,
                                 NoiseProfile profile,
                                 long lineId,
                                 GeneratedTxn txn,
                                 List<String> duplicateCandidates) throws Exception {
        long amount = netAmount(txn.amount(), profile);
        if (random.nextDouble() < profile.rounding()) {
            amount += random.nextBoolean() ? 1 : -1;
        }
        boolean amountMismatch = random.nextDouble() < profile.amountMismatch();
        boolean unexplainedFee = txn.amount() > 0
                && !amountMismatch
                && random.nextDouble() < profile.unexplainedFee();
        if (amountMismatch) {
            amount += random.nextInt(401) + 100;
        } else if (unexplainedFee) {
            amount -= UNEXPLAINED_FEE_MINOR_UNITS;
        }
        String bankLine = txn.merchantId() + "," +
                damagedReference(txn.reference(), random, profile) + "," +
                amount + ",USD," +
                shiftedValueDate(txn.bookedAt(), random, profile) + ",";
        bankWriter.write(lineId + ",1," + bankLine + "\n");
        duplicateCandidates.add(bankLine);
        if (amountMismatch) {
            truthWriter.write(lineId + "," + txn.id() + ",AMOUNT_MISMATCH\n");
            return lineId + 1;
        }
        if (unexplainedFee) {
            truthWriter.write(lineId + "," + txn.id() + ",UNEXPLAINED_FEE\n");
            return lineId + 1;
        }

        truthWriter.write(lineId + "," + txn.id() + ",\n");
        return lineId + 1;
    }

    private long writeSettlementLine(BufferedWriter bankWriter,
                                     BufferedWriter truthWriter,
                                     Random random,
                                     NoiseProfile profile,
                                     long lineId,
                                     List<GeneratedTxn> settlement,
                                     List<String> duplicateCandidates) throws Exception {
        GeneratedTxn first = settlement.get(0);
        long gross = settlement.stream().mapToLong(GeneratedTxn::amount).sum();
        long fees = netFees(gross, profile);
        long net = gross - fees;
        if (random.nextDouble() < profile.rounding()) {
            net += random.nextBoolean() ? 1 : -1;
        }

        String bankLine = first.merchantId() +
                ",SETTLEMENT-" + first.settlementId() + "," +
                net + ",USD," +
                shiftedValueDate(first.bookedAt(), random, profile) + "," +
                first.settlementId();
        bankWriter.write(lineId + ",1," + bankLine + "\n");
        duplicateCandidates.add(bankLine);
        for (GeneratedTxn txn : settlement) {
            truthWriter.write(lineId + "," + txn.id() + ",\n");
        }
        return lineId + 1;
    }

    private String damagedReference(String reference, Random random, NoiseProfile profile) {
        if (random.nextDouble() >= profile.referenceDamage()) return reference;
        int mode = random.nextInt(6);
        return switch (mode) {
            case 0 -> reference.length() <= 12 ? reference : reference.substring(0, 12);
            case 1 -> reference.toUpperCase();
            case 2 -> reference.replaceFirst("^0+", "");
            case 3 -> reference.substring(0, Math.min(reference.length(), 8)) + " " +
                    reference.substring(Math.min(reference.length(), 8));
            case 4 -> reference.replace("-", "-");
            default -> swapTwoCharacters(reference, random);
        };
    }

    private String swapTwoCharacters(String value, Random random) {
        if (value.length() < 2) return value;
        char[] chars = value.toCharArray();
        int first = random.nextInt(chars.length);
        int second = random.nextInt(chars.length);
        char temp = chars[first];
        chars[first] = chars[second];
        chars[second] = temp;
        return new String(chars);
    }

    private LocalDate shiftedValueDate(LocalDate bookedAt, Random random, NoiseProfile profile) {
        LocalDate valueDate = bookedAt.plusDays(random.nextInt(profile.maxDelay() + 1));
        if (valueDate.getDayOfWeek() == DayOfWeek.SATURDAY) valueDate = valueDate.plusDays(2);
        if (valueDate.getDayOfWeek() == DayOfWeek.SUNDAY) valueDate = valueDate.plusDays(1);
        return valueDate;
    }

    private long netAmount(long gross, NoiseProfile profile) {
        long fees = netFees(gross, profile);
        return gross - fees;
    }

    private long netFees(long gross, NoiseProfile profile) {
        long percentageFee = Math.round(Math.abs(gross) * profile.feePercent());
        long fee = percentageFee + profile.fixedFee();
        return gross < 0 ? -fee : fee;
    }

    private record GeneratedTxn(long id,
                                int merchantId,
                                String reference,
                                long amount,
                                String currency,
                                LocalDate bookedAt,
                                String kind,
                                String settlementId) {
        String csv() {
            return id + "," + merchantId + "," + reference + "," + amount + "," +
                    currency + "," + bookedAt + "," + kind + "," +
                    (settlementId == null ? "" : settlementId);
        }
    }

    private record NoiseProfile(String name,
                                double feePercent,
                                long fixedFee,
                                int maxDelay,
                                double missingInBank,
                                double extraInBank,
                                double duplicateBank,
                                double referenceDamage,
                                double rounding,
                                double amountMismatch,
                                double unexplainedFee) {
        static NoiseProfile forName(String name) {
            return switch (name.toLowerCase()) {
                case "low" -> new NoiseProfile("low", 0.008, 10, 1,
                        0.001, 0.001, 0.0005, 0.005, 0.01, 0.001, 0.0001);
                case "high" -> new NoiseProfile("high", 0.008, 10, 5,
                        0.01, 0.006, 0.004, 0.03, 0.05, 0.01, 0.0005);
                default -> new NoiseProfile("default", 0.008, 10, 3,
                        0.005, 0.003, 0.002, 0.01, 0.02, 0.003, 0.0002);
            };
        }
    }
}
