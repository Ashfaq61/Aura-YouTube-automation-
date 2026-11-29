# YouTube Data API v3 & Analytics OAuth 2.0 Setup Guide

AURA AI uses **Authorization Code Flow with PKCE** (`S256`) and redirects back to:
`com.aistudio.auraai.ytkmpq://oauth2redirect`

## Step-by-Step Setup in Google Cloud Console
1. Open [Google Cloud Console](https://console.cloud.google.com/) and select your project (`gen-lang-client-0893344263` or your own YouTube API project).
2. Enable **YouTube Data API v3** and **YouTube Analytics API**.
3. Configure the **OAuth consent screen** (External or Internal) and add your channel Google account as a Test User while in testing mode.
4. Requested Scopes:
   - `https://www.googleapis.com/auth/youtube`
   - `https://www.googleapis.com/auth/youtube.upload`
   - `https://www.googleapis.com/auth/youtube.force-ssl`
   - `https://www.googleapis.com/auth/yt-analytics.readonly`
5. Create an **OAuth 2.0 Client ID** (Application type: **Android** or **Web/Desktop** supporting custom URI redirect `com.aistudio.auraai.ytkmpq://oauth2redirect` with package `com.aistudio.auraai.ytkmpq` and SHA-1 `8E:2D:92:B5:55:8D:53:59:A9:5F:6D:9A:75:59:2F:B0:3C:A2:34:54`).
6. Open **Screen 2 (Channels)** in AURA AI, paste your Client ID, and tap **Connect YouTube**.

## Manual Channel Verification Note
Google enforces phone/account security verification when creating brand-new YouTube channels or unlocking custom thumbnails/long uploads. AURA never bypasses Google security checks—complete verification inside YouTube Studio if prompted, then reconnect.
