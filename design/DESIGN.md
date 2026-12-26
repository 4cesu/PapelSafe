# PapelSafe design: Road ahead

Approved 2026-12-26 (look A in `mockups/looks.html`). Icon: `icon.svg`.

**Idea:** Papers sit on a road of time. The gap between stops shows the time left, capped so far dates stay reachable. The road is the one bold element. Everything else stays quiet: plain rows and thin lines, no cards inside cards.

## Colours

| Role | Light | Dark |
|---|---|---|
| Background | `#F2F6F8` | `#000000` |
| Panels and bars | `#FFFFFF` | `#0E1A21` |
| Text | `#0D2A39` | `#EAF3F7` |
| Quiet text | `#4E6672` | `#9DB3BE` |
| Lines | `#CBD8DE` | `#263943` |
| Main | `#12435A` | `#8CC7E3` |
| On main | `#FFFFFF` | `#04202D` |
| Highlight | `#F2B84B` | `#F2B84B` |
| Urgent or error | `#A8261C` | `#FF9C90` |

Colour never carries meaning alone. A word, sign or shape always says the same thing.

## Type

Libre Franklin, bundled in the app (Open Font License). Digits line up in columns.
Screen title 26 / 800. Section title 17 / 700. Body 16 / 400, names 650. Small 14 / 400.

## Spacing and shape

Screen edge 20 on phones, 36 on tablets. Rows at least 58 high. Tap targets at least 48.
Corners: buttons 12, add button 18.

## Layout

- Phone: bottom bar with four places, add button bottom right.
- From 700 dp wide: side bar and two columns. Tablet: road on the left, the chosen paper on the right.
- Short landscape screens scroll as one page. Nothing is pinned over the content except the bars.
