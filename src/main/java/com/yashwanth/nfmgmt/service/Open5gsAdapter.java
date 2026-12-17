package com.yashwanth.nfmgmt.service;

import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.InputStreamReader;

@Service
public class Open5gsAdapter {

    public String getServiceStatus(String serviceName) {

        Process process = null;

        try {
            process = new ProcessBuilder(
                    "/usr/bin/systemctl",
                    "is-active",
                    serviceName
            ).start();

            if (!process.waitFor(
                    5, java.util.concurrent.TimeUnit.SECONDS)) {

                process.destroyForcibly();

                System.err.println(
                        "Status check timed out: " + serviceName
                );

                return "UNKNOWN";
            }

            String status = new String(
                    process.getInputStream().readAllBytes(),
                    java.nio.charset.StandardCharsets.UTF_8
            ).trim();

            String error = new String(
                    process.getErrorStream().readAllBytes(),
                    java.nio.charset.StandardCharsets.UTF_8
            ).trim();

            if (!error.isBlank()) {
                System.err.println(
                        "systemctl " + serviceName + ": " + error
                );
            }

            return switch (status) {
                case "active" -> "RUNNING";
                case "inactive", "failed" -> "STOPPED";
                default -> {
                    System.err.println(
                            "Unexpected status for " + serviceName
                            + ": " + status
                            + ", exit=" + process.exitValue()
                    );
                    yield "UNKNOWN";
                }
            };

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.err.println("Interrupted: " + serviceName);
            return "UNKNOWN";

        } catch (Exception e) {
            System.err.println(
                    "Failed to check " + serviceName
            );
            e.printStackTrace();
            return "UNKNOWN";

        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }

    public String restartService(String serviceName) {

        try {

            Process process = new ProcessBuilder(
                    "sudo",
                    "systemctl",
                    "restart",
                    serviceName
            ).start();

            int exitCode = process.waitFor();

            if (exitCode == 0) {
                return "RESTARTED";
            }

            return "RESTART_FAILED";

        } catch (Exception e) {

            return "ERROR: " + e.getMessage();
        }
    }
}
