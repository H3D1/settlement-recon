package com.h3d1.recon.generator;

import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

import java.io.BufferedWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.*;

@Command(name = "generator", mixinStandardHelpOptions = true)
public class GeneratorApp implements Runnable {
    @Option(names = "--n", defaultValue = "100000") int n;
    @Option(names = "--seed", defaultValue = "42") long seed;
    @Option(names = "--out", defaultValue = ".") Path out;
    @Option(names = "--noise", defaultValue = "default") String noise;

    public static void main(String[] args) { new CommandLine(new GeneratorApp()).execute(args); }

    @Override
    public void run() {
        try {
            Files.createDirectories(out);
            Random random = new Random(seed);
            Path internal = out.resolve("internal.csv");
            Path bank = out.resolve("bank.csv");
            Path truth = out.resolve("truth.csv");
            try (BufferedWriter iw = Files.newBufferedWriter(internal);
                 BufferedWriter bw = Files.newBufferedWriter(bank);
                 BufferedWriter tw = Files.newBufferedWriter(truth)) {
                iw.write("id,merchant_id,reference,amount,currency,booked_at,kind,settlement_id\n");
                bw.write("id,file_line,merchant_hint,reference_raw,amount,currency,value_date,settlement_id\n");
                tw.write("statement_line_id,internal_txn_id,expected_break\n");

                Map<Long, List<GeneratedTxn>> groups = new LinkedHashMap<>();
                for (int i = 1; i <= n; i++) {
                    long merchant = 1 + random.nextInt(250);
                    long amount = 1000 + random.nextInt(500000);
                    String kind = random.nextDouble() < 0.003 ? "CHARGEBACK" : random.nextDouble() < 0.033 ? "REFUND" : "PAYMENT";
                    if ("REFUND".equals(kind) || "CHARGEBACK".equals(kind)) amount = -amount;
                    String reference = String.format("P%05dM%012d", merchant, i);
                    LocalDate booked = LocalDate.of(2026, 1, 1).plusDays(random.nextInt(90));
                    long settlement = random.nextInt(100) < 65 ? -1 : ((i - 1) / 5 + 1);
                    GeneratedTxn txn = new GeneratedTxn(i, merchant, reference, amount, "USD", booked, kind, settlement);
                    iw.write(txn.csv());
                    groups.computeIfAbsent(settlement < 0 ? -i : settlement, k -> new ArrayList<>()).add(txn);
                }

                long lineId = 1;
                for (List<GeneratedTxn> group : groups.values()) {
                    if (group.size() > 1 && noiseEnabled()) {
                        long gross = group.stream().mapToLong(t -> t.amount).sum();
                        long fee = Math.round(gross * feeRate());
                        long net = gross - fee;
                        GeneratedTxn first = group.get(0);
                        bw.write(lineId + ",1," + first.merchant + ",SETTLEMENT-" + first.settlement + "," +
                                net + ",USD," + first.booked.plusDays(random.nextInt(4)) + "," + first.settlement + "\n");
                        for (GeneratedTxn txn : group) tw.write(lineId + "," + txn.id + ",\n");
                        lineId++;
                    } else {
                        for (GeneratedTxn txn : group) {
                            long fee = Math.round(txn.amount * feeRate());
                            long net = txn.amount - fee;
                            bw.write(lineId + ",1," + txn.merchant + "," + damagedReference(txn.reference, random) +
                                    "," + net + ",USD," + txn.booked.plusDays(random.nextInt(4)) + "," + (txn.settlement < 0 ? "" : txn.settlement) + "\n");
                            tw.write(lineId + "," + txn.id + ",\n");
                            lineId++;
                        }
                    }
                }
            }
            System.out.printf("Generated %d transactions with seed %d in %s%n", n, seed, out.toAbsolutePath());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private boolean noiseEnabled() { return !"low".equalsIgnoreCase(noise); }
    private double feeRate() { return "high".equalsIgnoreCase(noise) ? 0.015 : 0.008; }
    private String damagedReference(String reference, Random random) {
        if (random.nextDouble() > 0.01) return reference;
        char[] chars = reference.toCharArray();
        int pos = random.nextInt(chars.length);
        chars[pos] = Character.toUpperCase(chars[pos]);
        return new String(chars);
    }

    private record GeneratedTxn(long id, long merchant, String reference, long amount, String currency,
                                LocalDate booked, String kind, long settlement) {
        String csv() {
            return id + "," + merchant + "," + reference + "," + amount + "," + currency + "," + booked + "," + kind + "," +
                    (settlement < 0 ? "" : settlement) + "\n";
        }
    }
}
