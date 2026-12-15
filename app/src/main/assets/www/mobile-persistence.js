// Blockbench Mobile persistence layer.
// Mirrors localStorage (settings, themes, plugins, keybindings, interface)
// and IndexedDB project backups into native app storage, restores them
// before Blockbench boots, and auto-recovers projects left open.
(function () {
  var bridge = window.BlockbenchMobile;
  if (!bridge) return;

  // 1. Restore localStorage before the Blockbench bundle reads it.
  try {
    var snapshot = JSON.parse(bridge.getLocalStorageSnapshot() || '{}');
    Object.keys(snapshot).forEach(function (key) {
      try { localStorage.setItem(key, snapshot[key]); } catch (e) {}
    });
  } catch (e) { console.error('mobile-persistence restore', e); }

  function saveLocalStorage() {
    try {
      var out = {};
      for (var i = 0; i < localStorage.length; i++) {
        var key = localStorage.key(i);
        out[key] = localStorage.getItem(key);
      }
      bridge.saveLocalStorageSnapshot(JSON.stringify(out));
    } catch (e) { console.error('mobile-persistence save', e); }
  }

  function openBackupDb(callback) {
    var request = indexedDB.open('auto_backups', 1);
    request.onupgradeneeded = function () {
      var db = request.result;
      if (!db.objectStoreNames.contains('projects')) {
        db.createObjectStore('projects', { keyPath: 'uuid' });
      }
    };
    request.onsuccess = function () { callback(request.result); };
    request.onerror = function () { callback(null); };
  }

  function mirrorProjectBackups() {
    openBackupDb(function (db) {
      if (!db) return;
      try {
        var tx = db.transaction('projects', 'readonly');
        var req = tx.objectStore('projects').getAll();
        req.onsuccess = function () {
          var backups = req.result || [];
          try {
            bridge.saveProjectBackups(JSON.stringify(backups));
            // Library keeps projects on the home screen even after closing
            // them, like recent projects on PC. Only manual delete removes.
            var library = [];
            try { library = JSON.parse(bridge.getProjectLibrary() || '[]'); } catch (e) {}
            var deleted = [];
            try { deleted = JSON.parse(localStorage.getItem('bbmobile_deleted_recents') || '[]'); } catch (e) {}
            library = library.filter(function (x) { return deleted.indexOf(x.uuid) < 0; });
            backups.forEach(function (p) {
              if (!p || !p.uuid || !p.data || deleted.indexOf(p.uuid) >= 0) return;
              var i = library.findIndex(function (x) { return x.uuid === p.uuid; });
              if (i >= 0) { p.favorite = library[i].favorite; p.thumbnail = library[i].thumbnail; library[i] = p; } else library.push(p);
            });
            library.sort(function (a, b) { return (b.date || 0) - (a.date || 0); });
            bridge.saveProjectLibrary(JSON.stringify(library));
          } catch (e) {}
          db.close();
        };
        req.onerror = function () { db.close(); };
      } catch (e) { db.close(); }
    });
  }

  function backupNowAndMirror() {
    try {
      if (window.AutoBackup && window.Project &&
          (window.Outliner && Outliner.root.length || Project.textures.length)) {
        AutoBackup.backupOpenProject().then(mirrorProjectBackups).catch(mirrorProjectBackups);
        return;
      }
    } catch (e) {}
    mirrorProjectBackups();
  }

  // 2. Saved projects on the home screen, like recent projects on PC.
  // Nothing opens by itself: Walter picks which project to enter.
  function getLibrary() {
    try {
      var library = JSON.parse(bridge.getProjectLibrary() || '[]');
      if (!library.length) {
        var backups = JSON.parse(bridge.getProjectBackups() || '[]');
        if (backups.length) {
          bridge.saveProjectLibrary(JSON.stringify(backups));
          return backups;
        }
      }
      var deleted = [];
      try { deleted = JSON.parse(localStorage.getItem('bbmobile_deleted_recents') || '[]'); } catch (e) {}
      return library.filter(function (p) { return deleted.indexOf(p.uuid) < 0; });
    } catch (e) { return []; }
  }

  function openLibraryProject(project) {
    try {
      var parsed = JSON.parse(project.data);
      setupProject(Formats[parsed.meta.model_format] || Formats.free, project.uuid);
      Codecs.project.parse(parsed, 'backup.bbmodel');
    } catch (e) {
      console.error('open library project', e);
      alert('Não consegui abrir esse projeto: ' + e.message);
    }
  }

  function deleteLibraryProject(project) {
    var deleted = [];
    try { deleted = JSON.parse(localStorage.getItem('bbmobile_deleted_recents') || '[]'); } catch (e) {}
    if (deleted.indexOf(project.uuid) < 0) deleted.push(project.uuid);
    try { localStorage.setItem('bbmobile_deleted_recents', JSON.stringify(deleted)); } catch (e) {}
    var library = getLibrary().filter(function (p) { return p.uuid !== project.uuid; });
    bridge.saveProjectLibrary(JSON.stringify(library));
    var page = document.querySelector('#mobile_recent_page');
    if (page) { page.remove(); openRecentPage(); }
    renderLibrary(true);
  }

  var librarySignature = '';
  function captureThumbnail() {
    try {
      if (!window.Project || !window.MediaPreview || !window.Outliner || !Outliner.elements.length) return;
      var uuid = Project.uuid;
      MediaPreview.resize(270, 150);
      MediaPreview.loadAnglePreset(DefaultCameraPresets[0]);
      MediaPreview.setFOV(30);
      var boundingBox = Canvas.getModelBoundingBox();
      if (boundingBox.isEmpty()) MediaPreview.controls.target.set(0, 0, 0);
      else boundingBox.getCenter(MediaPreview.controls.target);
      var box = Canvas.getModelSize();
      var size = Math.max(box[0], box[1] * 2);
      var cameraDist = MediaPreview.camera.position.length();
      if (cameraDist > 0) MediaPreview.camera.position.multiplyScalar(size / cameraDist * 1.2);
      MediaPreview.screenshot({ crop: false }, function (url) {
        var library = getLibrary();
        var entry = library.find(function (p) { return p.uuid === uuid; });
        if (entry && url) {
          entry.thumbnail = url;
          bridge.saveProjectLibrary(JSON.stringify(library));
        }
      });
    } catch (e) { console.error('thumbnail', e); }
  }
  setInterval(captureThumbnail, 15000);

  function renderLibrary(force) {
    if (!window.Blockbench || !Blockbench.setup_successful) return;
    var startFiles = document.querySelector('#start_files');
    if (!startFiles || !startFiles.parentElement) return;
    var right = startFiles.parentElement;
    document.querySelectorAll('#start_screen .start_screen_section').forEach(function (el) {
      if (/recover|recuperar/i.test(el.textContent || '') &&
          !el.querySelector('#mobile_recent_projects')) el.remove();
    });
    var library = getLibrary().slice().sort(function (a, b) {
      if (!!a.favorite !== !!b.favorite) return a.favorite ? -1 : 1;
      return (b.date || 0) - (a.date || 0);
    });
    var signature = (document.documentElement.lang || '') + '|' + library.map(function (p) {
      return p.uuid + ':' + (p.date || 0) + ':' + (p.favorite ? 1 : 0) + ':' + (p.thumbnail ? p.thumbnail.length : 0);
    }).join('|');
    var existing = document.querySelector('#mobile_recent_section');
    if (!force && existing && signature === librarySignature) return;
    librarySignature = signature;
    if (existing) existing.remove();

    var section = document.createElement('section');
    section.id = 'mobile_recent_section';
    section.className = 'start_screen_section';
    var headingRow = document.createElement('div');
    headingRow.style.cssText = 'display:flex;align-items:center;justify-content:space-between';
    var heading = document.createElement('h2');
    heading.id = 'mobile_recent_heading';
    heading.textContent = (typeof tl === 'function' ? tl('mode.start.recent') : 'Recent');
    var arrow = document.createElement('button');
    arrow.innerHTML = '<i class="material-icons">arrow_forward</i>';
    arrow.title = (typeof tl === 'function' ? tl('mode.start.recent') : 'Recent');
    arrow.addEventListener('click', openRecentPage);
    headingRow.appendChild(heading);
    headingRow.appendChild(arrow);
    section.appendChild(headingRow);

    if (!document.querySelector('#mobile_recent_style')) {
      var style = document.createElement('style');
      style.id = 'mobile_recent_style';
      style.textContent =
        '#mobile_recent_projects{display:grid;grid-template-columns:repeat(3,1fr);gap:10px;justify-content:start;padding:0;margin:0}' +
        '#mobile_recent_projects .recent_project{width:auto;max-width:none;min-height:0}' +
        '#mobile_recent_projects .thumbnail_image{width:100%;height:72px;object-fit:cover;display:block}';
      document.head.appendChild(style);
    }
    var list = document.createElement('ul');
    list.id = 'mobile_recent_projects';
    list.className = 'recent_list_grid';
    if (!library.length) {
      var empty = document.createElement('div');
      empty.textContent = (typeof tl === 'function' ? tl('mode.start.no_recents') : 'No recently opened models');
      list.appendChild(empty);
    }
    library.slice(0, 9).forEach(function (project) {
      list.appendChild(buildRecentCard(project));
    });
    section.appendChild(list);
    right.insertBefore(section, startFiles);
  }

  function buildRecentCard(project) {
      var item = document.createElement('li');
      item.className = 'recent_project thumbnail';
      item.title = project.name || 'Projeto sem nome';
      if (project.thumbnail) {
        var img = document.createElement('img');
        img.className = 'thumbnail_image';
        img.src = project.thumbnail;
        img.loading = 'lazy';
        item.appendChild(img);
      }
      var name = document.createElement('span');
      name.className = 'recent_project_name';
      name.textContent = project.name || 'Projeto sem nome';
      item.appendChild(name);
      var date = document.createElement('span');
      date.className = 'recent_project_date';
      date.textContent = project.date
        ? new Date(project.date * 1000).toLocaleDateString(document.documentElement.lang || undefined) : '';
      item.appendChild(date);
      var favorite = document.createElement('div');
      favorite.className = 'recent_favorite_button' + (project.favorite ? ' favorite_enabled' : '');
      favorite.title = (typeof tl === 'function' ? tl('mode.start.recent.favorite') : 'Favorite');
      favorite.innerHTML = '<i class="fa_big icon fa-star ' + (project.favorite ? 'fas' : 'far') + '"></i>';
      favorite.addEventListener('click', function (event) {
        event.stopPropagation();
        var lib = getLibrary();
        var entry = lib.find(function (p) { return p.uuid === project.uuid; });
        if (entry) entry.favorite = !entry.favorite;
        bridge.saveProjectLibrary(JSON.stringify(lib));
        renderLibrary(true);
      });
      item.appendChild(favorite);
      var remove = document.createElement('div');
      remove.className = 'recent_favorite_button';
      remove.style.right = '34px';
      remove.title = (typeof tl === 'function' ? tl('generic.remove') : 'Remove');
      remove.innerHTML = '<i class="material-icons icon">clear</i>';
      remove.addEventListener('click', function (event) {
        event.stopPropagation();
        if (confirm('Remover esse projeto dos recentes?')) deleteLibraryProject(project);
      });
      item.appendChild(remove);
      item.addEventListener('click', function () {
        var page = document.querySelector('#mobile_recent_page');
        if (page) page.remove();
        openLibraryProject(project);
      });
      return item;
  }

  function openRecentPage() {
    var old = document.querySelector('#mobile_recent_page');
    if (old) old.remove();
    var library = getLibrary().slice().sort(function (a, b) {
      if (!!a.favorite !== !!b.favorite) return a.favorite ? -1 : 1;
      return (b.date || 0) - (a.date || 0);
    }).slice(0, 50);
    var page = document.createElement('div');
    page.id = 'mobile_recent_page';
    page.style.cssText = 'position:fixed;inset:0;z-index:9999;overflow:auto;padding:16px;background:var(--color-ui,#1c2026)';
    var header = document.createElement('div');
    header.style.cssText = 'display:flex;align-items:center;gap:12px;margin-bottom:14px';
    var back = document.createElement('button');
    back.innerHTML = '<i class="material-icons">arrow_back</i>';
    back.title = (typeof tl === 'function' ? tl('generic.back') : 'Back');
    back.addEventListener('click', function () { page.remove(); renderLibrary(true); });
    var title = document.createElement('h2');
    title.textContent = (typeof tl === 'function' ? tl('mode.start.recent') : 'Recent') + ' (' + library.length + ')';
    title.style.margin = '0';
    header.appendChild(back);
    header.appendChild(title);
    page.appendChild(header);
    var list = document.createElement('ul');
    list.id = 'mobile_recent_projects';
    list.className = 'recent_list_grid';
    if (!library.length) list.textContent = (typeof tl === 'function' ? tl('mode.start.no_recents') : 'No recently opened models');
    library.forEach(function (project) { list.appendChild(buildRecentCard(project)); });
    page.appendChild(list);
    document.body.appendChild(page);
  }

  setInterval(function () { renderLibrary(false); }, 1200);

  // 3. Keep native mirrors fresh.
  setInterval(saveLocalStorage, 2000);
  setInterval(backupNowAndMirror, 5000);
  document.addEventListener('visibilitychange', function () {
    if (document.visibilityState === 'hidden') {
      saveLocalStorage();
      backupNowAndMirror();
    }
  });
  window.addEventListener('beforeunload', saveLocalStorage);
  window.__bbMobileSaveAll = function () {
    saveLocalStorage();
    backupNowAndMirror();
  };
})();
