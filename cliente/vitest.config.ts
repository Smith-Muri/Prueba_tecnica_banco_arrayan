import { relative } from 'node:path';
import { defineConfig } from 'vitest/config';

export default defineConfig({
  plugins: [
    {
      // Angular pasa rutas absolutas como patrones de búsqueda. Si la carpeta que contiene el proyecto
      // tiene paréntesis, Vitest no encuentra las pruebas; con rutas relativas sí.
      name: 'pruebas-con-ruta-relativa',
      config(config) {
        if (config.test?.include) {
          config.test.include = config.test.include.map((ruta) =>
            relative(process.cwd(), ruta).replaceAll('\\', '/'),
          );
        }
      },
    },
  ],
});
