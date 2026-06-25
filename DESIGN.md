# Design System: Cinematique

A premium visual design framework optimized for movie/series database apps, review platforms, and streaming catalogs. **Cinematique** adopts a highly refined, minimalist neutral theme utilizing **Alexandria** as a single unified font family, combining the immersive darkness of **Spotify** with the visual-first layout of **RunwayML** and the high-density grid structures of **Linear.app**.

---

## 1. Visual Theme & Atmosphere

Cinematique treats the screen as a cinema hall: completely dark, allowing the movie posters and backdrops to serve as the sole source of color. The base canvas is a solid, deep black (`#09090b`).

Rather than introducing strong brand accent colors (like amber, red, or green), Cinematique uses a **neutral achromatic color system**. Active buttons, ratings, navigation highlights, and interactive states are indicated by **pure white (`#ffffff`)**, **subtle opacity changes**, and **fine borders**. This minimalist approach gives the application a premium, gallery-like editorial feel (similar to luxury portfolios and high-end design catalogs), ensuring the UI never competes with theatrical artwork.

Typography is unified under the single font family **Alexandria**. Alexandria's clean, modern geometric structure works exceptionally well for both headings and body text, and provides outstanding bilingual balance (Arabic & English scripts). Hierarchy is established purely through scale and weight shifts (from Thin 200 to Black 900) rather than switching typefaces, resulting in absolute design consistency and improved performance.

**Key Characteristics:**
- **Achromatic Minimalist Palette**: Deep black canvas (`#09090b`) with pure white (`#ffffff`) and slate-silver UI elements.
- **Glassmorphism**: Smoked glass panels (`rgba(15, 15, 20, 0.6)`) with `backdrop-filter: blur(20px)` and thin borders (`1px solid rgba(255, 255, 255, 0.08)`).
- **Unified Typography (Alexandria)**: One single font family for display, controls, and body text.
- **Tactile Hover States**: Hovering on elements triggers soft white glows (`rgba(255, 255, 255, 0.06)`) and subtle scaling transitions.
- **High-Density Metadata Layouts**: Linear-style information boards presenting dense metrics (runtimes, directors, categories) in clean, structured grids.

---

## 2. Color Palette & Roles

### Base Canvas & Surfaces
- **Cosmic Black** (`#09090b`): Base page background, the deep void.
- **Smoked Glass** (`rgba(15, 15, 20, 0.6)`): Card containers, panels, and sidebars (requires `backdrop-filter: blur(20px)`).
- **Elevated Slate** (`#18181b`): Card backgrounds and solid container overlays.
- **Interactive Gray** (`#27272a`): Muted buttons, search fields, active hover elements.

### Brand Accents & Semantics (Neutral Achromatic)
- **Active Accent** (`#ffffff`): Pure white for ratings, active controls, and main CTAs.
- **Silver Highlights** (`#e4e4e7`): Secondary interactive borders and focus rings.
- **Sunset Crimson** (`#e50914`): Secondary brand alert. Used for "Live/Trending" indicators, error/delete states, or streaming status.

### Typography Ink
- **Pure White** (`#ffffff`): Movie titles, primary heading text, active states.
- **Slate Silver** (`#a1a1aa`): Secondary labels, synopsis text, credits.
- **Muted Ash** (`#52525b`): Unchecked rating stars, inactive navigation, timestamps, and borders.

### Shadows & Glows
- **White Ambient Glow** (`rgba(255, 255, 255, 0.06) 0px 8px 32px`): Used on hover states of movie cards and active buttons.
- **Dark Shadow** (`rgba(0, 0, 0, 0.7) 0px 16px 48px`): Floating panels, dropdown lists, detail modal overlays.

---

## 3. Typography Rules

### Font Families
- **Unified Font Family**: `Alexandria`, sans-serif (Supports both Arabic and Latin scripts beautifully).

### Hierarchy

| Role | Font Family | Size | Weight | Line Height | Letter Spacing | Case / Style |
|------|-------------|------|--------|-------------|----------------|--------------|
| Movie Title (Hero) | Alexandria | 44px–56px | 800 (ExtraBold) / 900 (Black) | 1.15 | -1px | Title Case |
| Section Head | Alexandria | 24px–28px | 700 (Bold) | 1.25 | normal | Title Case |
| Card Title | Alexandria | 16px | 600 (SemiBold) | 1.30 | normal | Normal |
| UI Control / Tab | Alexandria | 14px | 500 (Medium) | normal | 0.5px | Sentence Case |
| Body / Synopsis | Alexandria | 15px | 400 (Regular) | 1.65 (readable) | normal | Normal |
| Metadata Label | Alexandria | 12px | 300 (Light) | normal | normal | Normal |
| Rating Indicator | Alexandria | 16px | 700 (Bold) | normal | normal | Normal |
| Badge Label | Alexandria | 11px | 600 (SemiBold) | normal | 1px | UPPERCASE |

---

## 4. Component Stylings

### 1. Movie Poster Card (Pinterest Style)
- **Aspect Ratio**: 2:3.
- **Background**: `#18181b` (acts as skeleton loader).
- **Border**: `1px solid rgba(255, 255, 255, 0.08)`.
- **Radius**: `12px` (soft, premium rounded corners).
- **Hover Action**: Scales up (`transform: scale(1.025)`), border transitions to pure white (`#ffffff`), and applies a soft white shadow glow (`rgba(255, 255, 255, 0.06) 0px 8px 32px`).
- **Footer Overlay**: Absolute positioned at bottom, fades in from transparent black (`rgba(0,0,0,0)`) to opaque black (`rgba(0,0,0,0.85)`), containing movie title and rating.

### 2. Rating Badge (Letterboxd Style)
- **Container**: `rgba(255, 255, 255, 0.05)` background with `1px solid rgba(255, 255, 255, 0.2)`.
- **Text Color**: `#ffffff` (White).
- **Icon**: Solid white star (`★`).
- **Typography**: `Alexandria` 14px Bold.
- **Radius**: `6px` or full pill (`999px`).

### 3. Glassmorphic Navigation Sidebar
- **Background**: `rgba(9, 9, 11, 0.8)` with a `24px` backdrop blur.
- **Width**: `240px` fixed.
- **Right Border**: `1px solid rgba(255, 255, 255, 0.06)`.
- **Active Navigation Item**: White text, white indicator dot on the left side, background shifts to `rgba(255, 255, 255, 0.05)`.

### 4. Cinematic Hero Trailer Panel (RunwayML style)
- **Aspect Ratio**: 21:9 or 16:9 landscape.
- **Background**: High-definition movie backdrop image or playing trailer video.
- **Overlay**: Radial gradient starting from center-right (transparent) to bottom-left (deep `#09090b` mask to contain readable typography).
- **Primary CTA Button**: Full pill, `#ffffff` (White) background, `#09090b` text, 14px bold, with a hover effect that scales the button.

### 5. Structured Metadata Grid (Linear style)
- **Grid Layout**: 4-column key-value metrics.
- **Metric Card**: Smoked glass background, `1px solid rgba(255, 255, 255, 0.04)`, `8px` corner radius.
- **Label**: `Slate Silver` (`#a1a1aa`) 11px Alexandria Light.
- **Value**: `Pure White` (`#ffffff`) 14px Alexandria SemiBold.

---

## 5. Layout & Grid Principles

```
+-------------------------------------------------------------+
|  SIDE  | [===== Cinematic Hero Trailer Banner =====]        |
|  NAV   | Movie Title (Large Alexandria Black)               |
|        | rating, year, run-time, watch trailer button        |
| (Glass |                                                    |
|  Blur) | +------------------------------------------------+ |
|        | |  Pinterest-style Masonry Feed / Detail Grid    | |
|        | |  [Poster 2:3]   [Poster 2:3]   [Poster 2:3]    | |
|        | |                 [Poster 2:3]                   | |
|        | |  [Poster 2:3]                  [Poster 2:3]    | |
|        | +------------------------------------------------+ |
+-------------------------------------------------------------+
```

### Discovery Feed (Pinterest Masonry)
- Adaptive grid spacing (`gap: 16px` or `24px`).
- No fixed row heights. Cards flow vertically to create a dynamic wall of posters and movie lists.
- Infinite scroll with custom transparent loading spinner.

---

## 6. Do's and Don'ts

### Do:
- **Do** allow the rich poster colors to shine; keep the interface achromatic (blacks/whites/grays).
- **Do** apply `backdrop-filter: blur(16px)` to overlays, modales, and popups to preserve the layered theater ambiance.
- **Do** use different weights of **Alexandria** (Black, Bold, SemiBold, Regular, Light, Thin) to create deep typography contrast.
- **Do** animate cards gently on hover (`transition: all 0.3s cubic-bezier(0.4, 0, 0.2, 1)`).

### Don't:
- **Don't** use a light canvas (white/gray background). Movie apps look washed out on bright backgrounds.
- **Don't** introduce colored icons, colored rating stars, or colored buttons. Keep the accents strictly neutral white/silver.
- **Don't** use heavy card shadows without a backdrop blur; shadows on deep black background look flat without blur layers.
- **Don't** mix different sans-serif or serif fonts. Stick exclusively to Alexandria.

---

## 7. Agent Prompt Guide

Use these prompt instructions when coding interface modules using **Cinematique**:

- **For Page Layout**:
  > "Create a viewport-locked layout with a fixed sidebar width 240px and a scrollable main body. Main background `#09090b`. Sidebar background `rgba(9, 9, 11, 0.8)` with `backdrop-filter: blur(24px)` and right border `1px solid rgba(255,255,255,0.06)`."
- **For Movie Card**:
  > "Create a 2:3 movie poster card with rounded corners of 12px. Background `#18181b`, border `1px solid rgba(255, 255, 255, 0.08)`. On hover, scale card by 1.025, change border to `#ffffff`, and apply shadow `rgba(255, 255, 255, 0.06) 0px 8px 32px`."
- **For Movie Details Header**:
  > "Build a header section with a landscape background image, masked with a linear gradient from transparent top-right to `#09090b` bottom-left. Title set in Alexandria Black at 48px, white text. Primary CTA button in full pill shape with background `#ffffff`, color `#09090b`, text-transform: uppercase, letter-spacing 1px, font-family Alexandria Bold."
- **For Detail Key-Value grid**:
  > "Create a 4-column key-value detail panel. Each metric card has background `rgba(255, 255, 255, 0.02)`, border `1px solid rgba(255, 255, 255, 0.04)`, radius 8px. Labels set to slate silver `#a1a1aa` 11px Alexandria Light, and values set to Alexandria SemiBold 14px `#ffffff`."
