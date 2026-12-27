package com.example.trading.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * B-114: the start and stop scripts are the only thing between a scheduled 09:00 start and a
 * morning of missed jobs, and nothing else tests them. These are source scans, like
 * {@link JvmDnsTest}: they pin the order of the phases and the rules that keep a failed start
 * visible, not the behaviour of Windows.
 */
class StartScriptContractTest {

    private static final String MAIN_CLASS = "com.example.trading.IntradayApplication";
    private static final String HELPER = "scripts\\app-process.ps1";

    private static String read(String file) throws IOException {
        return Files.readString(Path.of(file));
    }

    private static List<String> lines(String file) throws IOException {
        return read(file).lines().toList();
    }

    /** The top level of a .bat file: everything before the first subroutine label. */
    private static List<String> topLevel(String file) throws IOException {
        List<String> all = lines(file);
        int end = all.size();
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).trim().matches("^:[A-Za-z_]+\\s*$")) {
                end = i;
                break;
            }
        }
        return all.subList(0, end);
    }

    private static int indexOf(List<String> ls, String needle) {
        for (int i = 0; i < ls.size(); i++) {
            if (ls.get(i).contains(needle)) return i;
        }
        return -1;
    }

    @Test
    @DisplayName("The old app is stopped before target\\ is cleaned (B-174's hazard)")
    void freeportRunsBeforeTheBuild() throws IOException {
        List<String> top = topLevel("start-app.bat");
        int freeport = indexOf(top, "call :freeport");
        int build = indexOf(top, "call :build");
        assertThat(freeport).as("call :freeport at top level").isGreaterThanOrEqualTo(0);
        assertThat(build).as("call :build at top level").isGreaterThanOrEqualTo(0);
        assertThat(freeport).as("freeport must come before the build").isLessThan(build);
    }

    @Test
    @DisplayName("A failed build is retried after a wait that works without a console")
    void buildIsRetried() throws IOException {
        String s = read("start-app.bat");
        assertThat(s).contains("ping -n 16 127.0.0.1");
        assertThat(s).contains("goto build_try");
        // `timeout` errors when there is no console, which is how Task Scheduler runs this.
        assertThat(lines("start-app.bat").stream().map(String::trim)
                .filter(l -> !l.toUpperCase().startsWith("REM"))
                .noneMatch(l -> l.toLowerCase().matches("^timeout\\b.*|.*\\btimeout /t\\b.*")))
                .as("no `timeout` command").isTrue();
    }

    @Test
    @DisplayName("Each phase has its own redirect and the launch line has none of ours")
    void launchIsNotInsideARedirectOfOurs() throws IOException {
        List<String> top = topLevel("start-app.bat");
        int launch = indexOf(top, "start \"Intraday Trading App\"");
        assertThat(launch).as("the launch is at top level, not in a redirected subroutine")
                .isGreaterThanOrEqualTo(0);
        String line = top.get(launch);
        assertThat(line).doesNotContain("%LOG%").contains("> nul 2>&1");
        // Every `call :x` at top level carries its own redirect to the log.
        top.stream().map(String::trim).filter(l -> l.startsWith("call :"))
                .forEach(l -> assertThat(l).as(l).contains(">> \"%LOG%\""));
    }

    @Test
    @DisplayName("After the launch the script checks that the app actually came up")
    void launchIsVerified() throws IOException {
        List<String> top = topLevel("start-app.bat");
        int launch = indexOf(top, "start \"Intraday Trading App\"");
        int wait = indexOf(top, "-Action WaitListen");
        assertThat(wait).as("post-launch listener check").isGreaterThan(launch);
        assertThat(top.get(wait)).contains(HELPER).contains(">> \"%LOG%\"");
    }

    @Test
    @DisplayName("Both scripts find the app JVM through one helper, written once")
    void oneMatcherForBothScripts() throws IOException {
        assertThat(read("start-app.bat")).contains(HELPER).contains("-Action Stop");
        assertThat(read("stop-app.bat")).contains(HELPER).contains("-Action Stop");
        assertThat(read("start-app.bat")).doesNotContain(MAIN_CLASS);
        assertThat(read("stop-app.bat")).doesNotContain(MAIN_CLASS);
        String helper = read("scripts/app-process.ps1");
        assertThat(helper).contains(MAIN_CLASS);
        // It names what it stopped, with the start time, so a post-mortem can read it.
        assertThat(helper).contains("CreationDate");
    }

    @Test
    @DisplayName("stop-app.bat leaves a trace of what it did")
    void stopIsLogged() throws IOException {
        assertThat(read("stop-app.bat")).contains("logs\\stop-app.log");
    }
}
