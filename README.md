# Aitona

*A modern, private genealogy application.*

Aitona is genealogy software in Kotlin Multiplatform. It is a port of my (never published) Delphi software "Genealogio", later called "Free Longest Way Ago".

There are two apps:

- **Studio:** to edit family trees;
- **Viewer:** to view family trees.

There is one conversion program:

- **`gedcom-cli`**
  - to import a gedcom file to sqlite
  - to export sqlite to gedcom
  - it can be used standalone (without the apps or Cloudflare)
  
Aitona helps you explore, maintain and share your family history. Import existing GEDCOM genealogies, enrich them with information, photographs and documents, and explore your family through interactive visualizations.

Designed for families and invited contributors, it combines traditional genealogy data with a modern, intuitive interface.

**The name:** *aitona* is Basque for grandfather. It starts with "AI", and Aitona is also a
town in Catalonia, with two uneven towers, like father and son.

![Main Screen](docs/images/main.webp)

## Explore your family

Visualize your genealogy in different ways. Browse descendants, explore ancestors, or switch to graphical family charts.

The interactive charts make it easy to follow family relationships across generations, with photographs, names and life events bringing the family history to life.

![Chart view](docs/images/chart.webp)

![Fan view](docs/images/fan.webp)

## Maintain your genealogy

Edit individual records and family relationships, including:

- Names and personal details
- Birth, death, marriage and other events
- Notes and references
- Sources and citations

![Event editor](docs/images/event.webp)

## Organize portraits

Add portraits or other media to family members, either as individuals or as groups.

![Images with srrows](docs/images/arrows.webp)

![Image crops](docs/images/crop.webp)

## Gedcom


Import and export GEDCOM files to exchange genealogical information with other applications and preserve compatibility with the wider genealogy ecosystem.


## A place for family documents

Beyond traditional genealogy, Aitona includes a document portal.

Use it to collect, organize and share documents related to your family history. This provides a place for newsletters, historical records, scans, and other material that complements the structured family tree.

The portal is an independent feature, not related to GEDCOM.

## Private by design

Aitona is designed as an invite-only application.

Access is restricted to invited members, making it suitable for families who want to maintain their genealogy and share historical material within a private circle.

## Available everywhere

Built with Kotlin Multiplatform, Aitona runs on:

- Web (viewer and studio)
- Desktop (viewer and studio)
- Android (viewer only)
- iOS (viewer only)

Your family history is accessible across platforms, with a consistent application experience.

## Technology

The application is designed primarily for deployment on Cloudflare, with both client-side and server-side (Software-as-a-Service) components written in Kotlin.

Even without a Cloudflare account, you can run the application locally using the Cloudflare development environment (`wrangler`).

The server architecture is not inherently tied to Cloudflare: other JVM-based hosting environments are also possible (but not yet supported in the current code base).

---

**Your family history, connected.**

## Documentation

- [Technical documentation](docs/TECHNICAL.md)
- [Architecture](docs/ARCHITECTURE.md)
- [Data model](docs/SCHEMA.md)
- [GEDCOM support](docs/GEDCOM.md)
