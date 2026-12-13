import type { Metadata } from 'next';
import Link from 'next/link';
import './globals.css';

export const metadata: Metadata = {
  title: 'TOQ by OPPA',
  description: 'Campainha digital sem app e sem login para quem toca.',
};

export default function RootLayout({ children }: { children: React.ReactNode }) {
  return (
    <html lang="pt-BR">
      <body>
        <header className="topbar">
          <Link className="brand" href="/dashboard">
            TOQ by OPPA
          </Link>
          <nav aria-label="Principal">
            <Link href="/dashboard">Minhas campainhas</Link>
          </nav>
        </header>
        <main className="container">{children}</main>
      </body>
    </html>
  );
}
