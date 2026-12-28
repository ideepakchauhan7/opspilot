# Public website design

The landing page restores the original green Design B published on the OpsPilot 21st.dev canvas, version 2. Its original gradient, split hero, incident workflow illustrations, typography, section order, grid sizes, gaps, and padding are retained.

The language and technology strip was removed. Product descriptions were simplified. The hero badge, secondary button, installation command, and incident panel use opaque fills; no backdrop filter or glass effect is used.

The original Design B feature panels and FAQ remain in place. The later service-overview redesign and its replacement card layout are not used.

Previously consulted 21st.dev references: [Feature Card](https://21st.dev/@lavikatiyar/components/feature-card) and [FAQ Accordion Card](https://21st.dev/@cnippet-dev/components/faq-accordion-card). These references do not override the selected Design B composition.

## Magic UI Animated Shiny Text

[Animated Shiny Text](https://magicui.design/docs/components/animated-shiny-text) was retrieved with `npx shadcn@latest add @magicui/animated-shiny-text` in a temporary registry workspace. Its span, 100px shimmer width, gradient clipped to text, and eight-second keyframes are adapted directly to the static site's HTML/CSS. The existing badge dimensions and text are preserved. The base text stays dark for contrast and the animation is disabled for reduced-motion preferences.
