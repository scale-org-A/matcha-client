import { defineCollection } from 'astro:content';
import { glob } from 'astro/loaders';
import { z } from 'astro/zod';

const blog = defineCollection({
	// Load Markdown and MDX files in the `src/content/blog/` directory.
	loader: glob({ base: './src/content/blog', pattern: '**/*.{md,mdx}' }),
	schema: ({ image }) =>
		z.object({
			title: z.string(),
			description: z.string(),
			pubDate: z.coerce.date(),
			updatedDate: z.coerce.date().optional(),
			heroImage: z.optional(image()),

			// Release notes and ordinary posts share one collection: they belong in the same
			// chronological feed, and a reader looking for "what changed" should not have to check
			// two places. `version` is what distinguishes them.
			tags: z.array(z.string()).default([]),

			/** Set on release posts, e.g. "0.4.1". Renders as a version chip in the list. */
			version: z.string().optional(),
		}),
});

export const collections = { blog };
