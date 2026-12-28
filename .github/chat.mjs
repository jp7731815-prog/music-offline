// Prueba Mi Familia con tres personas contra una copia local de Firebase
import { chromium } from 'playwright-core';
import assert from 'node:assert';
const nav = await chromium.launch({ channel: 'chrome' }), mal = [];
const abre = async (nombre, tel) => {
  const c = await nav.newContext({ viewport: { width: 360, height: 800 } });
  await c.addInitScript(() => { window.NUBE_PRUEBA = { p: 'demo-mi-servicio', k: 'x', local: 1 }; window.Telefono = { compartir: x => window.com = x, hablar() {}, chat: x => (window.srv ||= []).push(x), chatListo: () => true, bateria() {} }; });
  const g = await c.newPage(); g.on('pageerror', e => mal.push(nombre + ': ' + e.message)); await g.route(/fonts\./, r => r.abort());
  await g.goto('file://' + process.cwd() + '/chat/index.html', { waitUntil: 'domcontentloaded' });
  await g.click('[data-a=reg]'); await g.fill('#f-n', nombre); await g.fill('#f-t', tel); await g.fill('#f-k', 'secreta1'); await g.click('#dk'); await g.waitForSelector('[data-a=unir]'); return g;
};
const cerrada = g => g.waitForSelector('#dg', { state: 'hidden' });
const j = await abre('Jorge', '313 100 0001'); await j.click('[data-a=crear]'); await j.fill('#f-n', 'Familia Palacios'); await j.click('#dk'); await j.waitForSelector('#nav:not([hidden])');
await j.click('nav [data-t=fam]'); await j.click('[data-a=invita]'); const cod = (await j.evaluate(() => window.com)).match(/pon: (\S+)/)[1]; console.log('código', cod);
const a = await abre('Abuelita', '+52 313 100 0002'), x = await abre('Desconocido', '3131000003');
for (const g of [a, x]) { await g.click('[data-a=unir]'); await g.fill('#f-c', cod.toLowerCase()); await g.click('#dk'); await g.waitForSelector('text=Falta que te acepten'); }
await j.waitForSelector('text=313 100 0002'); await j.locator('.row', { hasText: 'Abuelita' }).locator('[data-a=acep]').click(); await a.waitForSelector('#nav:not([hidden])');
// el desconocido no puede leer, escribir ni aceptarse solo
const fam = cod.replaceAll('-', ''), malo = await x.evaluate(async fam => { const B = 'https://www.gstatic.com/firebasejs/12.0.0/firebase-', { getApp } = await import(B + 'app.js'), { getAuth } = await import(B + 'auth.js'), d = await import(B + 'firestore.js'), db = d.getFirestore(getApp()), u = getAuth(getApp()).currentUser.uid, R = (...p) => d.doc(db, 'familias', fam, ...p), r = []; for (const f of [() => d.updateDoc(R('miembros', u), { ok: true }), () => d.getDocs(d.collection(db, 'familias', fam, 'miembros')), () => d.getDoc(R('chats', 'grupo')), () => d.setDoc(R('chats', 'grupo', 'mensajes', 'z'), { d: u, t: 'hola', f: '' }), () => d.getDocs(d.collection(db, 'familias')), () => d.updateDoc(R(), { nom: 'x' })]) try { await f(); r.push('PASÓ'); } catch (e) { r.push(e.code); } return r; }, fam);
assert.deepEqual(malo, Array(6).fill('permission-denied'));
await j.locator('.row', { hasText: 'Desconocido' }).locator('[data-a=quita]').click(); await j.click('#dk'); await x.waitForSelector('text=Ya no estás en esa familia.');
// mensaje directo, al instante y con Visto
await j.click('nav [data-t=cha]'); await j.locator('.li', { hasText: 'Abuelita' }).click(); await j.fill('#tx', 'Hola abuelita <b>1</b> https://example.com'); const t0 = Date.now(); await j.click('#es .go');
await a.waitForSelector('.li:has-text("Jorge") .nu'); console.log('llegó en', Date.now() - t0, 'ms'); await a.locator('.li', { hasText: 'Jorge' }).click(); await a.waitForSelector('.b:has-text("Hola abuelita <b>1</b>") a'); await j.waitForSelector('.b.yo:has-text("Visto")');
// foto
const [fc] = await Promise.all([a.waitForEvent('filechooser'), a.click('[data-a=foto]')]); await fc.setFiles({ name: 'f.png', mimeType: 'image/png', buffer: await a.screenshot() }); await j.waitForSelector('.b img'); await a.fill('#tx', 'Mira la foto'); await a.click('#es .go'); await j.waitForSelector('.b:has-text("Mira la foto")');
await j.screenshot({ path: 'chat-1.png' });
// borrar
await a.locator('.b.yo', { hasText: 'Mira la foto' }).click(); await a.click('#dk'); await j.waitForSelector('text=Mensaje borrado');
// grupo y tercera persona, que no ve el chat directo de los otros
const m = await abre('Mamá', '3131000004'); await m.click('[data-a=unir]'); await m.fill('#f-c', cod); await m.click('#dk'); await j.evaluate(() => window.atras()); await j.click('[data-t2=fam]'); await j.click('[data-a=acep]'); await m.waitForSelector('#nav:not([hidden])');
await m.locator('.li', { hasText: 'Familia Palacios' }).click(); await m.fill('#tx', 'Comemos a las 3'); await m.click('#es .go'); await j.click('nav [data-t=cha]'); await j.waitForSelector('.li:has-text("Mamá: Comemos a las 3")');
const espia = await m.evaluate(async fam => { const B = 'https://www.gstatic.com/firebasejs/12.0.0/firebase-', { getApp } = await import(B + 'app.js'), d = await import(B + 'firestore.js'), db = d.getFirestore(getApp()), us = (await d.getDocs(d.collection(db, 'familias', fam, 'miembros'))).docs, id = us.filter(u => ['Jorge', 'Abuelita'].includes(u.data().n)).map(u => u.id).sort().join('_'); try { await d.getDocs(d.collection(db, 'familias', fam, 'chats', id, 'mensajes')); return 'PASÓ'; } catch (e) { return e.code; } }, fam); assert.equal(espia, 'permission-denied');
// estados
await m.evaluate(() => window.atras()); await m.click('nav [data-t=est]'); await m.click('[data-a=estT]'); await m.fill('#f-t', 'Feliz año'); await m.click('#dk'); await cerrada(m); await j.click('nav [data-t=est]'); await j.locator('#est .li', { hasText: 'Mamá' }).click(); await j.waitForSelector('#ve:has-text("Feliz año")'); await j.click('[data-a=cierraE]'); await m.click('.w[data-a=verE]'); await m.waitForSelector('text=Lo vieron: Jorge'); await m.click('[data-a=borraE]'); await j.waitForSelector('text=Nadie ha subido estados');
// cambio de celular: entra con su número y sigue en la familia
const o = await (async () => { const c = await nav.newContext({ viewport: { width: 360, height: 800 } }); await c.addInitScript(() => { window.NUBE_PRUEBA = { p: 'demo-mi-servicio', k: 'x', local: 1 }; }); const g = await c.newPage(); g.on('pageerror', e => mal.push(e.message)); await g.route(/fonts\./, r => r.abort()); await g.goto('file://' + process.cwd() + '/chat/index.html', { waitUntil: 'domcontentloaded' }); await g.click('[data-a=ent]'); await g.fill('#f-t', '3131000002'); await g.fill('#f-k', 'secreta1'); await g.click('#dk'); return g; })(); await o.waitForSelector('.li:has-text("Jorge")');
assert.ok(JSON.parse((await a.evaluate(() => window.srv)).at(-1)).fam === fam); assert.deepEqual(mal, []); console.log('CHAT BIEN'); await nav.close();
