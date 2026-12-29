import { useEffect } from 'react';
import { gsap, ScrollTrigger, prefersReducedMotion } from '../lib/gsap';

/**
 * One-time scroll reveal for a list of elements, e.g. the blog list's cards.
 *
 * Distinct from the pinned-scroll sections below: those scrub continuously with scroll position,
 * this simply plays once as each element crosses into view and then leaves it alone.
 */
export function useReveal(containerRef: React.RefObject<HTMLElement | null>, selector: string) {
	useEffect(() => {
		const container = containerRef.current;
		if (!container) return;

		const targets = gsap.utils.toArray<HTMLElement>(selector, container);
		if (targets.length === 0) return;

		targets.forEach((el) => el.classList.add('reveal-init'));

		if (prefersReducedMotion()) {
			targets.forEach((el) => el.classList.add('is-visible'));
			return;
		}

		const triggers = targets.map((el) =>
			ScrollTrigger.create({
				trigger: el,
				start: 'top 95%',
				once: true,
				onEnter: () => el.classList.add('is-visible'),
			}),
		);

		return () => {
			triggers.forEach((trigger) => trigger.kill());
		};
	}, [containerRef, selector]);
}
