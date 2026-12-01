# PeerStack UI architecture

Discover is the signed-in home. Use a charcoal canvas, slate profile surfaces, readable DM Sans text, and a blue primary action. Place Discover, Requests, Connections and Profile in desktop navigation and a mobile bottom bar.

| Screen | Layout and actions |
|---|---|
| Discover | One profile card with photo, name, city, experience, skills and match reasons. Support swipe and labeled Ignore and Connect buttons. |
| Recommended | Group the loaded profiles by shared skills, nearby location and education. Open a peer profile from each card. |
| Search preferences | A desktop side panel or mobile sheet offers Anywhere and Nearby. Offer a city picker and one-shot device location, a 5–100 km radius with a 50 km default, and controls to clear location and change discoverability. Show rounded distances. |
| Requests and connections | Use compact profile rows. Pending requests offer Accept and Reject. Accepted connections offer Message. Keep failed actions retryable. |
| Profile | Place identity and avatar above bio, skills, experience, education and links. Open edits in a dialog on desktop and a full-screen form on mobile. |
| Chat | Put the participant header above scrollable history and anchor the composer at the bottom. Preserve scroll position when loading older messages. Surface pending, failed and read states as the backend supports them. |
| Public and account screens | Provide a landing page, centered login and signup forms, Google and GitHub sign-in, password recovery and the existing policy and contact pages. |

Keep controls keyboard accessible and visible in empty states. Support reduced motion for swipes. Restore the session through the profile endpoint on page load. See the [frontend migration plan](FRONTEND_MIGRATION.md) for integration and acceptance criteria.
