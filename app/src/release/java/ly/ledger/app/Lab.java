package ly.ledger.app;

/** Test builds only talk to local test servers (see src/debug). In the released app this does nothing. */
final class Lab {
    private Lab() {}
    static String url(String u) { return u; }
    static String pageScript() { return null; }
}
