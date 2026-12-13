import path from 'node:path';
import { defineConfig } from 'vitest/config';

// Alias idêntico ao tsconfig ("@/*": ["./src/*"]) para que os testes
// possam importar os handlers reais das rotas (src/app/api/...).
export default defineConfig({
  resolve: {
    alias: {
      '@': path.resolve(__dirname, './src'),
    },
  },
});
