import gsap from 'gsap';

export function prefersReducedMotion(): boolean {
  if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') {
    return false;
  }
  return window.matchMedia('(prefers-reduced-motion: reduce)').matches;
}

export function animateCardEntrance(target: gsap.TweenTarget): gsap.core.Tween {
  if (prefersReducedMotion()) {
    return gsap.fromTo(target, { opacity: 0 }, { opacity: 1, duration: 0.14, ease: 'power1.out', clearProps: 'opacity' });
  }
  return gsap.fromTo(
    target,
    { y: 12, opacity: 0 },
    { y: 0, opacity: 1, duration: 0.28, ease: 'power3.out', clearProps: 'transform,opacity' },
  );
}

export function animateStepTransition(target: gsap.TweenTarget, direction: 1 | -1 = 1): gsap.core.Tween {
  if (prefersReducedMotion()) {
    return gsap.fromTo(target, { opacity: 0 }, { opacity: 1, duration: 0.14, ease: 'power1.out', clearProps: 'opacity' });
  }
  return gsap.fromTo(
    target,
    { x: direction * 18, opacity: 0 },
    { x: 0, opacity: 1, duration: 0.24, ease: 'power3.out', clearProps: 'transform,opacity' },
  );
}

export function animateStaggerItems(container: HTMLElement | null, selector: string): gsap.Context | null {
  if (!container) return null;
  const nodes = container.querySelectorAll(selector);
  if (nodes.length === 0) return null;

  return gsap.context(() => {
    if (prefersReducedMotion()) {
      gsap.fromTo(nodes, { opacity: 0 }, { opacity: 1, duration: 0.15, ease: 'power1.out', clearProps: 'opacity' });
      return;
    }
    gsap.fromTo(
      nodes,
      { y: 10, opacity: 0 },
      {
        y: 0,
        opacity: 1,
        duration: 0.24,
        stagger: { amount: Math.min(0.16, nodes.length * 0.025), from: 'start' },
        ease: 'power3.out',
        clearProps: 'transform,opacity',
      },
    );
  }, container);
}

export function animateModalIn(backdrop: HTMLElement | null, panel: HTMLElement | null): gsap.Context | null {
  if (!backdrop && !panel) return null;
  return gsap.context(() => {
    if (backdrop) {
      gsap.fromTo(backdrop, { opacity: 0 }, { opacity: 1, duration: 0.18, ease: 'power2.out' });
    }
    if (panel) {
      if (prefersReducedMotion()) {
        gsap.fromTo(panel, { opacity: 0 }, { opacity: 1, duration: 0.15, ease: 'power1.out', clearProps: 'opacity' });
      } else {
        gsap.fromTo(
          panel,
          { scale: 0.95, y: 6, opacity: 0 },
          { scale: 1, y: 0, opacity: 1, duration: 0.22, ease: 'power3.out', clearProps: 'transform,opacity' },
        );
      }
    }
  });
}

export function animateDrawerIn(panel: HTMLElement | null): gsap.core.Tween | null {
  if (!panel) return null;
  if (prefersReducedMotion()) {
    return gsap.fromTo(panel, { opacity: 0 }, { opacity: 1, duration: 0.16, ease: 'power1.out', clearProps: 'opacity' });
  }
  return gsap.fromTo(
    panel,
    { y: 18, opacity: 0, scale: 0.97 },
    { y: 0, opacity: 1, scale: 1, duration: 0.26, ease: 'power3.out', clearProps: 'transform,opacity' },
  );
}

export function animateProgressScaleX(el: HTMLElement | null, percent: number): void {
  if (!el) return;
  const clamped = Math.max(0.04, Math.min(1, percent / 100));
  gsap.to(el, {
    scaleX: clamped,
    duration: prefersReducedMotion() ? 0 : 0.22,
    ease: 'power2.out',
    overwrite: 'auto',
  });
}
