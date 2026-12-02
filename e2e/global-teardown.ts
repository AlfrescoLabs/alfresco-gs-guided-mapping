import { execFileSync } from 'node:child_process';
import path from 'node:path';
import { composeFiles, PROJECT } from './global-setup';

export default async function globalTeardown(): Promise<void> {
  execFileSync('docker', ['compose', '-p', PROJECT, ...composeFiles(), 'down', '-v'], {
    cwd: path.resolve(__dirname, '..'),
    stdio: 'inherit',
  });
}
