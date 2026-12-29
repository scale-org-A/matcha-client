// @ts-check

import mdx from '@astrojs/mdx';
import sitemap from '@astrojs/sitemap';
import react from '@astrojs/react';
import { defineConfig, fontProviders } from 'astro/config';

import tailwindcss from '@tailwindcss/vite';

// https://astro.build/config
export default defineConfig({
	// TODO: replace with the real domain once one is registered; this only affects canonical
	// URLs, the sitemap and the RSS feed.
	site: 'https://lllincoln.github.io',
	base: '/matcha-client',

	integrations: [mdx(), sitemap(), react()],

	// The same TrueType files the client ships in matcha-client/src/main/resources/fonts, copied
	// into src/assets/fonts. Serving the client's own faces is what makes the site's text look
	// like the application's rather than merely similar to it.
	fonts: [
		{
			provider: fontProviders.local(),
			name: 'Inter',
			cssVariable: '--font-inter',
			fallbacks: ['system-ui', 'sans-serif'],
			options: {
				variants: [
					{
						src: ['./src/assets/fonts/Inter_18pt-Regular.ttf'],
						weight: 400,
						style: 'normal',
						display: 'swap',
					},
					{
						src: ['./src/assets/fonts/Inter_18pt-Medium.ttf'],
						weight: 500,
						style: 'normal',
						display: 'swap',
					},
					{
						src: ['./src/assets/fonts/Inter_18pt-SemiBold.ttf'],
						weight: 600,
						style: 'normal',
						display: 'swap',
					},
					{
						src: ['./src/assets/fonts/Inter_18pt-Bold.ttf'],
						weight: 700,
						style: 'normal',
						display: 'swap',
					},
				],
			},
		},
		{
			provider: fontProviders.local(),
			name: 'Montserrat',
			cssVariable: '--font-montserrat',
			fallbacks: ['system-ui', 'sans-serif'],
			options: {
				variants: [
					{
						src: ['./src/assets/fonts/Montserrat-ExtraBold.ttf'],
						weight: 800,
						style: 'normal',
						display: 'swap',
					},
				],
			},
		},
	],

	vite: {
		plugins: [tailwindcss()],
	},
});
