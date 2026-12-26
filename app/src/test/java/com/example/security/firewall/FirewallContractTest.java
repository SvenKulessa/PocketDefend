package com.example.security.firewall;

import java.io.File;
import org.junit.Test;

public final class FirewallContractTest {
    @Test public void bulletin() throws Exception { FirewallContract.bulletins(); }
    @Test public void packetBoundaries() throws Exception { FirewallContract.packets(); }
    @Test public void pinnedRules() throws Exception { FirewallContract.rules(new File("src/main/assets")); }
    @Test public void privateJournal() { FirewallContract.journal(); }
}
