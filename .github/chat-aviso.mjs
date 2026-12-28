// Prepara una familia de prueba en la copia de Firebase y manda un mensaje, para ver si el celular avisa
import fs from 'node:fs';
const P = 'demo-mi-servicio', AU = 'http://127.0.0.1:9099/identitytoolkit.googleapis.com/v1/accounts:', DB = `http://127.0.0.1:8080/v1/projects/${P}/databases/(default)/documents`, FAM = 'PRUEBA234567';
const api = async (u, o) => { const r = await fetch(u, { ...o, headers: { 'Content-Type': 'application/json', ...o.headers } }), j = await r.json(); if (!r.ok) throw Error(u + ' ' + JSON.stringify(j)); return j; };
const s = x => ({ stringValue: x }), dueno = { Authorization: 'Bearer owner' };
const doc = (ruta, fields) => api(`${DB}/${ruta}`, { method: 'PATCH', headers: dueno, body: JSON.stringify({ fields }) });
if (process.argv[2] === 'preparar') {
  const correo = `t3131111111@${P}.firebaseapp.com`, u = await api(AU + 'signUp?key=x', { method: 'POST', body: JSON.stringify({ email: correo, password: 'secreta1', returnSecureToken: true }) });
  await doc(`familias/${FAM}`, { dueno: s('otra'), nom: s('Familia') }); await doc(`familias/${FAM}/miembros/${u.localId}`, { n: s('Tío'), t: s('3131111111'), ok: { booleanValue: true } });
  fs.writeFileSync('/tmp/uid', u.localId); console.log(JSON.stringify({ correo, clave: 'secreta1', uid: u.localId, fam: FAM, k: 'x', p: P, local: '10.0.2.2' }));
} else {
  const u = fs.readFileSync('/tmp/uid', 'utf8'), id = ['otra', u].sort().join('_'), t = { timestampValue: new Date().toISOString() };
  await doc(`familias/${FAM}/chats/${id}`, { m: { arrayValue: { values: id.split('_').map(s) } }, ult: s(process.argv[3]), ut: t, ud: s('otra'), un: s('Mamá'), ls: { mapValue: { fields: { otra: t } } } }); console.log('mandado');
}
