/**
 * Shared GSAP setup.
 *
 * Registering ScrollTrigger here, once, rather than in every section component keeps the plugin
 * registration idempotent regardless of import order or React StrictMode's double-invoke.
 */
import { gsap } from 'gsap';
import { ScrollTrigger } from 'gsap/ScrollTrigger';

gsap.registerPlugin(ScrollTrigger);

export { gsap, ScrollTrigger };

/** True if the visitor asked for reduced motion; sections skip pinning and scrubbing for these. */
export const prefersReducedMotion = () =>
	typeof window !== 'undefined' && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
