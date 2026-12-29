// Shared site data. Anything that appears in more than one place, or that will need updating
// when the project ships a release, lives here rather than inline in a component.

export const SITE_TITLE = 'Matcha Client';
export const SITE_TAGLINE = 'A better cup of Java.';
export const SITE_DESCRIPTION = 'Matcha Client is a fully open source, modern Minecraft PvP modpack that features plenty of mods and only free cosmetics.';

export const REPO = 'https://github.com/lllincoln/matcha-client';
export const REPO_RELEASES = `${REPO}/releases`;
export const REPO_ISSUES = `${REPO}/issues`;
export const REPO_CONTRIBUTING = `${REPO}/blob/main/CONTRIBUTING.md`;
export const REPO_LICENSE = `${REPO}/blob/main/LICENSE`;

// Astro's BASE_URL isn't guaranteed to have a trailing slash, so every internal link is built
// from this rather than concatenating BASE_URL directly.
export const SITE_BASE = import.meta.env.BASE_URL.endsWith('/')
	? import.meta.env.BASE_URL
	: `${import.meta.env.BASE_URL}/`;

export const BLOG_HREF = `${SITE_BASE}blog`;

export const NAV_LINKS = [
	{ label: 'Blog', href: BLOG_HREF },
	{ label: 'GitHub', href: REPO }
];

/** Platform install targets, matching the installer artefacts in the releases. */
export const PLATFORMS = [
	{
		id: 'windows',
		name: 'Windows',
		artifact: 'matcha-installer-windows.exe',
		note: 'Windows 10 and 11',
		warning: 'Click More info, then Run anyway.',
	},
	{
		id: 'macos',
		name: 'macOS',
		artifact: 'matcha-installer-macos',
		note: 'Apple silicon and Intel',
		warning: 'Right-click the file, then choose Open.',
	},
	{
		id: 'linux',
		name: 'Linux',
		artifact: 'matcha-installer-linux',
		note: 'Any modern distribution',
		warning: 'chmod +x the file, then run it.',
	},
] as const;

/** The repo's modules, for the anatomy and footer sections. */
export const MODULES = [
	{ name: 'matcha-client', blurb: 'The client itself', lang: 'Java' },
	{ name: 'matcha-server', blurb: 'A matching server build', lang: 'Java' },
	{ name: 'matcha-realtime-server', blurb: 'Presence and identity', lang: 'Rust' },
	{ name: 'matcha-gradle-plugin', blurb: 'Build tooling', lang: 'Java' },
	{ name: 'matcha-installer', blurb: 'The desktop installer', lang: 'Rust + TS' },
] as const;
