# AirPlay integration

This launcher optionally shows an AirPlay pill next to Settings. It is
hidden if the separately installed integration build of AirPlay Server is
missing, disabled at the package level, or not signed by the same certificate.
The launcher neither implements the receiver nor changes built-in Chromecast.

- Off: OK starts the receiver.
- Ready or Connected: OK stops it, including any active cast.
- Starting: wait for the service result.
- Error: OK retries.
- Hold OK on the AirPlay icon to open the receiver's Settings without toggling it.

The receiver owns persistent enablement and the live session state. The pill
updates while the launcher is visible; it does not keep a background poller.
The receiver's video UI may require the Android TV overlay permission to
open automatically. It returns to the previous screen when the last sender
disconnects, without stopping the listener or dismissing manually opened settings.

For a reversible test build, leave the original launcher installed and build
with `-PlauncherApplicationId=com.gathin.tvhome.airplaytest`. Install both test
APKs signed by the same local key. Do not select the test package as the
default Home until the full round trip is confirmed. The original F-Droid
receiver can remain installed but should not run alongside the test receiver
on the same port.
