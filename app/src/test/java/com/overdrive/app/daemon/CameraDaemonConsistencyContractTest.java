package com.overdrive.app.daemon;

import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.junit.Test;

/**
 * Source-contract tests for the camera-daemon consistency fixes (drive-start
 * restart loop, undebounced parked ACC-ON disarm, sentry arming/keep-alive).
 * Same style as {@link CameraDaemonRestartSafetyContractTest}: the properties
 * asserted here are ORDERING and GATING invariants inside methods too large to
 * unit-test directly, pinned via indexOf over the source so a refactor that
 * silently drops a guard fails the build's test run instead of the field.
 */
public class CameraDaemonConsistencyContractTest {

    @Test
    public void stallMonitorStandsDownWhileRestartInFlight() throws IOException {
        String source = readRepositoryFile(
                "app/src/main/java/com/overdrive/app/camera/PanoramicCameraGpu.java");
        // The frame-stall monitor must carry the same restartInProgress gate as
        // the dead-slot branch: without it, every watchdog tick during the
        // ACC-ON handoff reopen queues a restart post that can drain after the
        // reopen completes and tear down the fresh camera (sentry->drive
        // recording blackout).
        int stallEntry = source.indexOf(
                "if (!cameraYielded && stallClock > 0 &&");
        int stallGate = source.indexOf(
                "!restartInProgress.get()", stallEntry);
        int stallBody = source.indexOf("long timeSinceFrame", stallEntry);
        assertTrue(stallEntry >= 0);
        assertTrue(stallGate > stallEntry);
        assertTrue("the gate must be part of the stall monitor's entry "
                + "condition, before its body", stallGate < stallBody);
    }

    @Test
    public void staleStallRestartIsRejectedBeforeZeroFrameCounting()
            throws IOException {
        String source = readRepositoryFile(
                "app/src/main/java/com/overdrive/app/camera/PanoramicCameraGpu.java");
        int restart = source.indexOf("private void restartCameraAfterError()");
        int guard = source.indexOf(
                "sinceOpen < FRAME_STALL_WARMUP_GRACE_MS && frameCounter == frameCounterAtOpen",
                restart);
        int zeroFrameCount = source.indexOf(
                "consecutiveZeroFrameRestarts++", restart);
        assertTrue(restart >= 0);
        assertTrue(guard > restart);
        // Order is load-bearing: rejecting a stale post must leave the
        // zero-frame escalation counter untouched (no reopen happened, so no
        // zero-frame evidence).
        assertTrue(guard < zeroFrameCount);
    }

    @Test
    public void disarmWatchdogRequiresConsecutiveConfirmations()
            throws IOException {
        String source = readRepositoryFile(
                "app/src/main/java/com/overdrive/app/daemon/CameraDaemon.java");
        assertTrue(source.contains(
                "private static final int ACC_ON_DISARM_CONFIRMATIONS = 2;"));
        int watchdog = source.indexOf(
                "log(\"ACC-ON disarm watchdog started\");");
        int confirm = source.indexOf(
                "consecutiveCleanOn < ACC_ON_DISARM_CONFIRMATIONS", watchdog);
        int admit = source.indexOf("onObservedAccStateChanged", confirm);
        assertTrue(watchdog >= 0);
        // A single clean hardware-ON poll must not disarm a parked sentry:
        // the confirmation check must precede the admission call.
        assertTrue(confirm > watchdog);
        assertTrue(admit > confirm);
    }

    @Test
    public void probeAccOnContradictionIsDebouncedBeforeCacheWrite()
            throws IOException {
        String source = readRepositoryFile(
                "app/src/main/java/com/overdrive/app/recording/RecordingModeManager.java");
        assertTrue(source.contains("private boolean confirmHardwareAccOn()"));
        int offGuard = source.indexOf(
                "if (ipcAuthoritative && ipcCurrent && !isOn)");
        int onGuard = source.indexOf(
                "if (ipcAuthoritative && !ipcCurrent && isOn)", offGuard);
        int onConfirm = source.indexOf("confirmHardwareAccOn()", onGuard);
        int writeThrough = source.indexOf(
                "com.overdrive.app.monitor.AccMonitor.setAccState(isOn)", onGuard);
        assertTrue(offGuard >= 0);
        // The ON-direction contradiction guard must sit between the existing
        // OFF-direction guard and the generic write-through: a transient clean
        // ON reading flipping the AccMonitor cache is what trips the sentry
        // engine's per-frame ACC auto-disable.
        assertTrue(onGuard > offGuard);
        assertTrue(onConfirm > onGuard);
        assertTrue(writeThrough > onConfirm);
    }

    @Test
    public void scheduleSuppressedParkStillStartsTheScheduleChecker()
            throws IOException {
        String source = readRepositoryFile(
                "app/src/main/java/com/overdrive/app/daemon/CameraDaemon.java");
        int suppression = source.indexOf(
                "log(\"SCHEDULE: Surveillance suppressed on ACC OFF");
        int checkerStart = source.indexOf(
                "startScheduleChecker(transitionGeneration);", suppression);
        int pipelineStart = source.indexOf(
                "Runnable startSentryPipeline", suppression);
        assertTrue(suppression >= 0);
        assertTrue(checkerStart > suppression);
        // The checker must start INSIDE the suppression branch, before the
        // sentry-pipeline path this early return never reaches — it is the only
        // component that arms sentry when the window opens mid-park.
        assertTrue(checkerStart < pipelineStart);
    }

    @Test
    public void keepAlivePredicateHasSurveillanceRungFirst() throws IOException {
        String pipeline = readRepositoryFile(
                "app/src/main/java/com/overdrive/app/surveillance/GpuSurveillancePipeline.java");
        assertTrue(pipeline.contains("public boolean isSurveillanceKeepAlive()"));

        String rmm = readRepositoryFile(
                "app/src/main/java/com/overdrive/app/recording/RecordingModeManager.java");
        int predicate = rmm.indexOf("pipeline.setKeepAlivePredicate(() -> {");
        int sentryRung = rmm.indexOf(
                "pipeline.isSurveillanceKeepAlive()", predicate);
        int modeGate = rmm.indexOf("if (!modeActive) return false;", predicate);
        assertTrue(predicate >= 0);
        assertTrue(sentryRung > predicate);
        // During sentry, modeActive is false — the surveillance rung must run
        // before that early false or an armed sentry reports "tear it down".
        assertTrue(sentryRung < modeGate);
    }

    private static String readRepositoryFile(String relativePath) throws IOException {
        Path current = Paths.get(System.getProperty("user.dir"))
                .toAbsolutePath().normalize();
        while (current != null) {
            Path candidate = current.resolve(relativePath);
            if (Files.isRegularFile(candidate)) {
                return new String(
                        Files.readAllBytes(candidate), StandardCharsets.UTF_8);
            }
            Path fromModule = current.resolve(
                    relativePath.replaceFirst("^app/", ""));
            if (Files.isRegularFile(fromModule)) {
                return new String(
                        Files.readAllBytes(fromModule), StandardCharsets.UTF_8);
            }
            current = current.getParent();
        }
        throw new AssertionError("Could not locate " + relativePath);
    }
}
