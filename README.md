# Xingchi AI — Android starter

Arabic-first native Android client scaffold with multiple encrypted API profiles, model discovery, Responses API chat requests, and experimental image/video endpoint probes.

## Build a Release APK
Run GitHub Actions → **Build Android Release APK** (`workflow_dispatch`), then download the `Xingchi-AI-Release` artifact. The workflow builds `assembleRelease` only; it does not build Debug.

## Important compatibility note
The Xingchi API site was inspected on 2026-12-13. Publicly indexed integration notes report:
- Base URL: `https://api.xingchiapi.com/v1`
- `GET /models`
- Responses API at `POST /responses`
- `POST /chat/completions` may be disabled.
- The service may restrict API calls to explicitly supported client applications. A native Android app must not spoof or bypass that access policy. If the service rejects the app with `client_not_allowed`, ask Xingchi support for an officially supported mobile/custom-client integration or allowlisting.

Image and video paths in this starter are probes, not confirmed Xingchi capabilities. The exact model IDs, request schemas, asynchronous task polling, result URLs and download authorization must be confirmed from the model detail/API documentation for each media model before enabling production media workflows. Do not assume every key or model supports all capabilities.

## Security
API keys are stored with AndroidX EncryptedSharedPreferences backed by Android Keystore. Do not share APKs that contain a preconfigured key. HTTPS only.

## Current scope
This is a starter implementation, not a verified production release. It currently displays raw provider JSON. Media download/gallery integration, image upload/edit, audio workflows, background video polling and robust history UI remain to be implemented after the provider's exact media contract is verified.
