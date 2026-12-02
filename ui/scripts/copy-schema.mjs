// Copies the shared JSON Schema files into the UI assets. The schema folder at the repository
// root is the single source; Angular only serves assets from inside its own workspace.
import { cpSync, mkdirSync, readdirSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const uiRoot = join(dirname(fileURLToPath(import.meta.url)), '..');
const source = join(uiRoot, '..', 'schema');
const target = join(uiRoot, 'src', 'assets', 'schema');

mkdirSync(target, { recursive: true });
for (const file of readdirSync(source).filter((name) => name.endsWith('.json'))) {
  cpSync(join(source, file), join(target, file));
}
