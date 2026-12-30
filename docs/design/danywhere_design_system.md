---
name: "Danywhere Design System"
description: "Dark-mode-only native Android utility aesthetic with deep navy surfaces, subtle upper aurora glows, and selective liquid glass chrome."
---

## Overview

Danywhere is a personal native Android tool for downloading social media videos and transcribing audio to text, written in casual Indonesian. The interface feels calm, fast, and nocturnal: a near-black navy canvas keeps focus on the user's link input and active downloads while subtle upper aurora glows add atmosphere without visual noise. Liquid glass is reserved strictly for floating navigation, the primary link input card, and bottom sheets; all list items and secondary cards sit on flat, semi-transparent panels with zero backdrop blur.

## Colors

The palette is strictly dark mode, anchored on a deep near-black navy background (`#07080F`) and lifted by three aurora accent hues—violet (`#7C5CFF`), cyan (`#22D3EE`), and emerald (`#34D399`). High-contrast white text (`#F1EFFB`) and muted gray secondary text (`#90909A`) ensure effortless legibility on dark surfaces.

- **Background & Surfaces:** `#07080F` forms the root canvas, with `#12131E` for flat semi-transparent list panels and `#1A1B23` for elevated containers.
- **Aurora Accents:** `aurora-violet` (`#7C5CFF`), `aurora-cyan` (`#22D3EE`), and `aurora-emerald` (`#34D399`) power the subtle top ambient glow, progress indicators, and primary gradient action.
- **Liquid Glass:** Translucent surface fills (`#181A28` / `rgba(255,255,255,0.06)`) with thin light borders (`#2F3038`) and soft top highlights, used exclusively on the floating bottom navigation bar, the link input card, and bottom sheets.

```yaml
colors:
  background: "#07080F"
  on-background: "#F1EFFB"
  surface: "#12131E"
  on-surface: "#F1EFFB"
  surface-container: "#1A1B23"
  on-surface-container: "#F1EFFB"
  surface-glass: "#161826"
  on-surface-glass: "#F1EFFB"
  on-surface-muted: "#90909A"
  outline: "#2F3038"
  outline-glass: "#3E4052"
  primary: "#603CE2"
  on-primary: "#FFFFFF"
  aurora-violet: "#7C5CFF"
  on-aurora-violet: "#07080F"
  aurora-cyan: "#22D3EE"
  on-aurora-cyan: "#07080F"
  aurora-emerald: "#34D399"
  on-aurora-emerald: "#07080F"
  error: "#FF5449"
  on-error: "#07080F"
```

## Typography

**Plus Jakarta Sans** is used across all headlines, body copy, and interactive labels for its geometric clarity and friendly proportions in casual Indonesian UI copy. **JetBrains Mono** is paired for URLs, timestamps, file sizes, and progress percentages with `tabular-nums`.

Icons: Material Symbols Rounded

```yaml
typography:
  headline-lg:
    fontFamily: "Plus Jakarta Sans"
    fontSize: 28px
    fontWeight: 700
    lineHeight: 34px
    letterSpacing: -0.4px
  headline-md:
    fontFamily: "Plus Jakarta Sans"
    fontSize: 22px
    fontWeight: 700
    lineHeight: 28px
    letterSpacing: -0.25px
  title-lg:
    fontFamily: "Plus Jakarta Sans"
    fontSize: 18px
    fontWeight: 600
    lineHeight: 24px
    letterSpacing: -0.1px
  title-md:
    fontFamily: "Plus Jakarta Sans"
    fontSize: 16px
    fontWeight: 600
    lineHeight: 22px
    letterSpacing: 0px
  body-md:
    fontFamily: "Plus Jakarta Sans"
    fontSize: 14px
    fontWeight: 400
    lineHeight: 20px
    letterSpacing: 0px
  body-sm:
    fontFamily: "Plus Jakarta Sans"
    fontSize: 12px
    fontWeight: 400
    lineHeight: 16px
    letterSpacing: 0.1px
  label-lg:
    fontFamily: "Plus Jakarta Sans"
    fontSize: 15px
    fontWeight: 600
    lineHeight: 20px
    letterSpacing: 0px
  label-sm:
    fontFamily: "Plus Jakarta Sans"
    fontSize: 12px
    fontWeight: 500
    lineHeight: 14px
    letterSpacing: 0.2px
  mono-sm:
    fontFamily: "JetBrains Mono"
    fontSize: 12px
    fontWeight: 500
    lineHeight: 16px
    letterSpacing: 0px
```

## Layout & Spacing

Designed for a `390px` mobile-first Android viewport with generous breathing room and minimum `48dp` (`48px`) touch targets on every button, input, platform chip, and bottom-bar tab. A 4px base grid governs all padding and gaps, with `20px` horizontal page margins and `120px` bottom clearance so scrolling content never collides with the floating glass bottom bar.

```yaml
spacing:
  gutter-xs: 4px
  gutter-sm: 8px
  gutter-md: 12px
  gutter-lg: 16px
  gutter-xl: 20px
  section: 24px
  touch-min: 48px
```

## Elevation & Depth

Hierarchy relies on a strict two-tier surface rule:
1. **Liquid Glass (Selective):** Used ONLY on the floating bottom navigation bar, the primary link input card, and bottom sheets. Styled with translucent background (`bg-surface-glass/65`), `backdrop-blur-xl`, a thin 1px light border (`border-white/15`), and a soft top inner highlight (`inset 0 1px 0 rgba(255,255,255,0.16)`).
2. **Flat Semi-Transparent Panels (Default):** Used for all list items (such as active download/transcription rows), supported platform pills, and secondary info blocks. Styled with `bg-surface/75`, a subtle 1px border (`border-white/5`), and **no backdrop blur**.

## Shapes

Large rounded corners give the interface a tactile, modern Android feel. Outer cards and the floating navigation dock use `24px`–`28px` radii, buttons and inputs use `16px`–`20px`, and pills or progress bars use full capsule rounding.

```yaml
rounded:
  sm: 8px
  DEFAULT: 12px
  md: 16px
  lg: 20px
  xl: 24px
  2xl: 28px
  full: 9999px
```

## Motion & Micro-interaction

Interactions feel immediate and fluid. Tap states scale subtly (`0.98`) within `120ms`, progress bars animate smoothly with `transform` or width transitions, and bottom sheets enter with an `ease-out` deceleration curve. Ambient aurora glows remain static to avoid distraction.

```yaml
motion:
  tap-feedback:
    duration: 120ms
    delay: 0ms
    timingFunction: ease-out
  sheet-enter:
    duration: 240ms
    delay: 0ms
    timingFunction: cubic-bezier(0.2, 0, 0, 1)
```

## Voice & Content Strategy

All UI copy uses **casual, friendly Indonesian** ("Tempel link di sini", "Sedang berjalan", "Transkrip dari file di HP"). Keep labels concise, action-oriented, and free of stiff formal phrasing. Numbers, percentages, and durations use `tabular-nums` for clean alignment.

## Components

Component implementations live as individual HTML sticker sheet files in
`components/`. Each file contains the canonical, styled HTML components with
`<!-- COMPONENT: name -->` comment markers. Read each file before use.

- **Button** → `@components/button.html` — `button-primary`, `button-icon`, `button-with-icon`
- **Card** → `@components/card.html` — `card-elevated`, `card-action`, `card-interactive`, `card-interactive-2`
- **Input Field** → `@components/input-field.html` — `input-field-text`, `input-field-icon`
- **Tabs** → `@components/tabs.html` — `tabs-horizontal`, `tabs-with-icon`
- **Typography** → `@components/typography.html` — `typography-display`, `typography-body`, `typography-label`
