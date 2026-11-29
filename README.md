# Workflow Radar

A mobile-friendly, installable web app for monitoring GitHub Actions runs across repositories.

## Features

- Monitor public repositories without signing in.
- Enter a fine-grained GitHub personal access token to find accessible repositories and read runs from private repositories.
- Filter recent runs by active, failed, and successful status; open a run directly on GitHub.
- Keep the token in page memory only. It is not written to source files, local storage, or the service worker cache.
- Save only the repository list in the current browser.
- Install as a web app on supported mobile browsers and load its shell offline. Run data requires an internet connection.

## Token permissions

Create a fine-grained token restricted to the repositories you want to monitor. Grant **Actions: Read-only** and **Metadata: Read-only**. Never paste a token into source code or commit it to this repository. Clear the field or close the app to discard it.

## Run locally

Open `index.html` for public repository monitoring. Some browsers restrict API requests from `file://`; serve the folder over HTTP for reliable local use. GitHub Pages also serves the app over HTTPS and supports installation on compatible devices.

The app uses GitHub's REST API directly from the browser. It does not send credentials to a separate server.

