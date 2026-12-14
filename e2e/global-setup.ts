import { execFileSync } from 'node:child_process';
import path from 'node:path';

const ROOT = path.resolve(__dirname, '..');
export const PROJECT = 'gm-e2e';

export function composeFiles(): string[] {
  const files = ['compose.yaml', 'e2e/compose.e2e.yaml'];
  if (!process.env.E2E_AI) {
    files.push('e2e/compose.e2e-stub-ai.yaml');
  }
  return files.flatMap((file) => ['-f', path.join(ROOT, file)]);
}

async function waitFor(
  url: string,
  headers: Record<string, string>,
  timeoutMs: number,
  ready: (body: string) => boolean = () => true,
): Promise<void> {
  const end = Date.now() + timeoutMs;
  while (Date.now() < end) {
    try {
      const response = await fetch(url, { headers });
      if (response.status === 200 && ready(await response.text())) {
        return;
      }
    } catch {
      // Not up yet.
    }
    await new Promise((resolve) => setTimeout(resolve, 3000));
  }
  throw new Error(`Timeout waiting for ${url}`);
}

/** Starts the tool, the stub AI and Alfresco 25.3.0 with Compose, waits for them, then seeds the test data. */
export default async function globalSetup(): Promise<void> {
  execFileSync('docker', ['compose', '-p', PROJECT, ...composeFiles(), 'up', '-d', '--build'], {
    cwd: ROOT,
    stdio: 'inherit',
  });
  await waitFor('http://127.0.0.1:8090/api/config', {}, 300_000);
  if (!process.env.E2E_AI) {
    // The app checks the AI at start and every 60 s; the tests expect the stub AI to be available.
    await waitFor('http://127.0.0.1:8090/api/config', {}, 120_000, (body) => JSON.parse(body).ai?.available === true);
  }
  const basic = 'Basic ' + Buffer.from('admin:admin').toString('base64');
  await waitFor(
    'http://127.0.0.1:8092/alfresco/api/-default-/public/alfresco/versions/1/people/-me-',
    { Authorization: basic },
    600_000,
  );
  // A kept stack (E2E_KEEP_STACK) is already seeded; the seed cannot run twice.
  const seeded = await fetch(
    'http://127.0.0.1:8092/alfresco/api/-default-/public/alfresco/versions/1/nodes/-root-?relativePath=Sites/legal',
    { headers: { Authorization: basic } },
  );
  if (seeded.status === 200) {
    return;
  }
  const mvnw = path.join(ROOT, 'service', 'mvnw');
  const pom = path.join(ROOT, 'service', 'pom.xml');
  execFileSync(mvnw, ['-f', pom, '-q', 'install', '-DskipTests'], { cwd: ROOT, stdio: 'inherit' });
  execFileSync(
    mvnw,
    [
      '-f',
      pom,
      '-q',
      '-pl',
      'connector-alfresco',
      'exec:java',
      '-Dexec.classpathScope=test',
      '-Dexec.mainClass=dev.guidedmapping.connector.alfresco.seed.SeedMain',
      '-Dexec.args=http://127.0.0.1:8092 admin admin',
    ],
    { cwd: ROOT, stdio: 'inherit' },
  );
}
