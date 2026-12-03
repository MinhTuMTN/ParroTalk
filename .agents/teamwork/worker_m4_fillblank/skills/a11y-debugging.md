# a11y-debugging Reference Summary
- Semantic HTML and ARIA labels: interactive elements need accessible names, forms need associated labels.
- Keyboard navigation: visible focus states, no keyboard traps, Enter key handling.
- Tap targets: minimum 44x44px (or 48x48px) touch targets with proper spacing.
- Screen readers: ARIA live regions (`aria-live="polite"` or `"assertive"`) to announce state transitions (e.g. answer correct/incorrect).
- Contrast: clear text contrast against backgrounds.
