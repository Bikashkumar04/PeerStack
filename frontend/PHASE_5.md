# Phase 5 — Discover

Discover is the signed-in home. Open **Search preferences** on that screen and
choose **Anywhere** or **Nearby**. For Nearby, select a city from the built-in
list or use your device location. Set a radius from 5 to 100 km and save.
The city list is a starter set. Browser location works in other places when
permission is granted. Device location needs a secure context, such as HTTPS
or localhost during development.

Only enable **Show my profile in Discover** if you want verified members to
see your profile details. Save your display name in Profile to appear in
results. Clear location to remove your saved point and return to Anywhere.

Use the match groups to browse the loaded cards. Expand **View profile
details** for additional information. **Connect** sends a request through the
existing Connections API. **Ignore** removes the profile from your future
recommendations. On a touch screen, swiping right connects and swiping left
ignores. The labeled buttons also work with the keyboard.

To check locally, sign in with two verified accounts in separate browser
sessions. Save a profile for each. Enable discoverability on one, choose the
same city on both, and run a Nearby search on the other. Change the radius and
city, then try Anywhere and clear the saved location. Send a request and
confirm it appears in Connections.
