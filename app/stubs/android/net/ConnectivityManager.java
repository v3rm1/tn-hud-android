package android.net;

/** Compile-only: NetworkCallback(int flags) is API 31 (FLAG_INCLUDE_LOCATION_INFO, for the Wi-Fi name). The build
 *  deletes this outer class after compiling the stubs, so the platform's ConnectivityManager is used and only the
 *  nested NetworkCallback below is seen by javac (the stubs come first on the boot class path). */
public class ConnectivityManager {
    public static class NetworkCallback {
        public static final int FLAG_INCLUDE_LOCATION_INFO = 1;
        public NetworkCallback() { }
        public NetworkCallback(int flags) { }
        public void onAvailable(Network network) { }
        public void onLosing(Network network, int maxMsToLive) { }
        public void onLost(Network network) { }
        public void onUnavailable() { }
        public void onCapabilitiesChanged(Network network, NetworkCapabilities caps) { }
        public void onLinkPropertiesChanged(Network network, LinkProperties lp) { }
    }
}
