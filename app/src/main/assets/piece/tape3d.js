/*
  들퍼레's cassette deck in three.js, over tape.js's drawing (a module after deck3d.js, sharing its three through the page's
  importmap). Not drawn yet: until it is, the cassette is tape.js's 2D deck, which stays under any 3D picture as its fallback.
  When it draws, it does as deck3d.js does: nothing made before the cassette is seen (0.7 s of the piece's frames, #gyTape in
  view, the home screen not saying hidden), at most 30 frames a second and only when something moved, everything let go
  after a while out of sight, the machine from window.__gyTape.LAY and its state from __gyTape.state().
*/
const api = window.__gyTapeDeck = window.__gyTapeDeck || { ready: false, started: false, css: null, draws: 0, bakes: 0, opt: {}, stats: () => ({ css: null }) };
export default api;
