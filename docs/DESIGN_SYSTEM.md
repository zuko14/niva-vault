# Design system — "Nocturne & Brass"

## Direction
Three directions were considered:
1. **Glass & neon** (frosted panels, vivid gradients): common in vault apps, heavy on GPU blur, dated quickly. Rejected.
2. **Clinical white** (bank-app minimalism): trustworthy but cold for personal memories. Rejected.
3. **Nocturne & Brass**: warm graphite surfaces like a camera body or a watch case, bone-white type, one brass
   accent used only where it means something (primary action, focus, selection, the emblem). Editorial serif titles
   give it the feel of a private album rather than a utility. **Chosen.**

The emblem is a six-blade iris (aperture): it reads as "camera", "lens" and "opening/closing" at once. It is closed
on the lock screen and opens on unlock; it breathes slowly in empty states and turns during imports.

## Colour
| Token | Dark | Light | Use |
|---|---|---|---|
| background | #0E0D0B | #F4F0E8 | page |
| surface | #161512 | #FAF7F1 | cards, empty cells |
| raised | #1F1D19 | #FFFFFF | sheets, dialogs, nav pill |
| overlay | #292621 | #EBE5DA | icon tiles in sheets |
| line | #35312B | #DCD4C6 | hairlines, outlines |
| text / secondary / tertiary | #F1ECE2 / #A59E92 / #6F695F | #1C1A16 / #5E574C / #8E8679 | type |
| brass | #D6A85A | #946A22 | the one accent |
| danger / success / warning | #E6705F / #93B98C / #E3B866 | #B4412F / #4C7A47 / #9A6B12 | status only |
| stage | #050504 | #050504 | viewer is always dark |

Brass on the light theme is darkened to keep ≥4.5:1 contrast for text on paper.

## Type
Serif (platform Noto Serif, no bundled font, works offline) for display (36 sp) and titles (26 sp). System sans for
everything you read or tap: headline 17 sp semibold, body 15/22, caption 13/18, label 14 medium, overline 11 sp
tracked capitals. PIN digits use a light 28 sp numeral.

## Space, shape, elevation
4 dp scale (4, 8, 12, 16, 20, 24, 32, 48), 20 dp page margin. Corners: 10 small, 16 medium, 24 large, pill.
Photos are edge to edge with 2 dp gutters (photo-first, no rounded cells in the grid); selection insets a cell and
rounds it. Elevation is expressed by surface tone plus a hairline, and a soft shadow only on floating elements.

## Motion
Easing: emphasized (0.2, 0, 0, 1), decelerate (0.05, 0.7, 0.1, 1), accelerate (0.3, 0, 0.8, 0.15).
Durations: 160 / 280 / 440 ms. Springs only for direct touch (press scale 0.9–0.96).
- Unlock: the iris opens, then the vault rises in (fade + 0.96→1 scale). Lock is instant.
- Grid → viewer: shared-element transition on the tapped photo; swipe down to dismiss with scale and fade.
- Wrong PIN: horizontal shake keyframes and red dots, plus haptic tick per key press.
- Selection: cells inset with a settle spring; check badges scale in.
- Nav pill: selected tab expands to reveal its label.

## Components
`PrimaryButton`, `SecondaryButton`, `QuietButton`, `IconAction` (48 dp target), `Pill`, `SettingRow`, `Card`,
`PageHeader`, `NivaTextField`, `NivaDialog`, `PinDots`, `PinPad`, `SecretEntry`, `MediaThumbnail`, `FloatingNavBar`,
`ImportProgressCard`, `SelectionBar`, `SelectionTray`, `AddSourceSheet`, `AlbumPickerSheet`, `ToastHost`,
`Aperture` / `BreathingAperture`, `ProgressLine`.

## Accessibility
All icon buttons carry content descriptions; PIN dots announce "n of 6 digits entered"; touch targets ≥44 dp;
text uses sp; contrast checked for both themes; nothing relies on colour alone (icons accompany status colours).
