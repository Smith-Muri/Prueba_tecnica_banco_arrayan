import { Component, inject } from '@angular/core';

import { Cobros } from './cobros';
import { SESION } from './sesion';

@Component({
  selector: 'app-root',
  imports: [Cobros],
  template: `
    <header class="encabezado">
      <p class="marca">Banco Arrayán</p>
      <p>{{ sesion.nombre }}</p>
    </header>
    <main><app-cobros /></main>
  `,
})
export class App {
  protected readonly sesion = inject(SESION);
}
