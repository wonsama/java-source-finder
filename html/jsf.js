(function () {
  "use strict";

  const GROUP_COUNT = 8;
  const THEME_STORAGE_KEY = "jsf-viewer-theme";

  // Fallback SVG paths (Google Material Symbols Outlined) for file:// protocol where external <use> is blocked by CORS
  const FALLBACK_ICONS = {
    "icon-account-tree": "M600-120v-120H440v-400h-80v120H80v-320h280v120h240v-120h280v320H600v-120h-80v320h80v-120h280v320H600ZM160-600h120v-160H160v160Zm520 0h120v-160H680v160Zm0 400h120v-160H680v160Z",
    "icon-upload": "M440-200h80v-167l64 64 56-57-160-160-160 160 57 56 63-63v167ZM240-80q-33 0-56.5-23.5T160-160v-640q0-33 23.5-56.5T240-880h320l240 240v480q0 33-23.5 56.5T720-80H240Zm280-520v-200H240v640h480v-440H520ZM240-800v200-200 640-640Z",
    "icon-search": "M784-120 532-372q-30 24-69 38t-83 14q-109 0-184.5-75.5T120-580q0-109 75.5-184.5T380-840q109 0 184.5 75.5T640-580q0 44-14 83t-38 69l252 252-56 56ZM380-400q75 0 127.5-52.5T560-580q0-75-52.5-127.5T380-760q-75 0-127.5 52.5T200-580q0 75 52.5 127.5T380-400Z",
    "icon-close": "m256-200-56-56 224-224-224-224 56-56 224 224 224-224 56 56-224 224 224 224-56 56-224-224-224 224Z",
    "icon-dark": "M480-120q-150 0-255-105T120-480q0-150 105-255t255-105q14 0 27.5 1t26.5 3q-41 29-65.5 75.5T444-660q0 90 63 153t153 63q55 0 101-24.5t75-65.5q2 13 3 26.5t1 27.5q0 150-105 255T480-120Zm0-80q88 0 158-48.5T740-375q-20 5-40 8t-40 3q-123 0-209.5-86.5T364-660q0-20 3-40t8-40q-78 32-126.5 102T200-480q0 116 82 198t198 82Zm-10-270Z",
    "icon-light": "M480-360q50 0 85-35t35-85q0-50-35-85t-85-35q-50 0-85 35t-35 85q0 50 35 85t85 35Zm0 80q-83 0-141.5-58.5T280-480q0-83 58.5-141.5T480-680q83 0 141.5 58.5T680-480q0 83-58.5 141.5T480-280ZM200-440H40v-80h160v80Zm720 0H760v-80h160v80ZM440-760v-160h80v160h-80Zm0 720v-160h80v160h-80ZM256-650l-101-97 57-59 96 100-52 56Zm492 496-97-101 53-55 101 97-57 59Zm-98-550 97-101 59 57-100 96-56-52ZM154-212l101-97 55 53-97 101-59-57Zm326-268Z",
    "icon-copy": "M360-240q-33 0-56.5-23.5T280-320v-480q0-33 23.5-56.5T360-880h360q33 0 56.5 23.5T800-800v480q0 33-23.5 56.5T720-240H360Zm0-80h360v-480H360v480ZM200-80q-33 0-56.5-23.5T120-160v-560h80v560h440v80H200Zm160-240v-480 480Z",
    "icon-check": "M382-240 154-468l57-57 171 171 367-367 57 57-424 424Z",
    "icon-expand": "M480-120 300-300l58-58 122 122 122-122 58 58-180 180ZM358-598l-58-58 180-180 180 180-58 58-122-122-122 122Z",
    "icon-collapse": "m356-160-56-56 180-180 180 180-56 56-124-124-124 124Zm124-404L300-744l56-56 124 124 124-124 56 56-180 180Z",
    "icon-reset": "M440-122q-121-15-200.5-105.5T160-440q0-66 26-126.5T260-672l57 57q-38 34-57.5 79T240-440q0 88 56 155.5T440-202v80Zm80 0v-80q87-16 143.5-83T720-440q0-100-70-170t-170-70h-3l44 44-56 56-140-140 140-140 56 56-44 44h3q134 0 227 93t93 227q0 121-79.5 211.5T520-122Z",
    "icon-chevron-right": "M504-480 320-664l56-56 240 240-240 240-56-56 184-184Z",
    "icon-chevron-down": "M480-344 240-584l56-56 184 184 184-184 56 56-240 240Z",
    "icon-loop": "M160-160v-80h110l-16-14q-52-46-73-105t-21-119q0-111 66.5-197.5T400-790v84q-72 26-116 88.5T240-478q0 45 17 87.5t53 78.5l10 10v-98h80v240H160Zm400-10v-84q72-26 116-88.5T720-482q0-45-17-87.5T650-648l-10-10v98h-80v-240h240v80H690l16 14q49 49 71.5 106.5T800-482q0 111-66.5 197.5T560-170Z",
    "icon-more": "M240-400q-33 0-56.5-23.5T160-480q0-33 23.5-56.5T240-560q33 0 56.5 23.5T320-480q0 33-23.5 56.5T240-400Zm240 0q-33 0-56.5-23.5T400-480q0-33 23.5-56.5T480-560q33 0 56.5 23.5T560-480q0 33-23.5 56.5T480-400Zm240 0q-33 0-56.5-23.5T640-480q0-33 23.5-56.5T720-560q33 0 56.5 23.5T800-480q0 33-23.5 56.5T720-400Z",
    "icon-interface": "M680-120q-50 0-85-35t-35-85q0-6 1-12l-131-76q-16 14-36.5 21t-43.5 7q-50 0-85-35t-35-85q0-50 35-85t85-35q23 0 43.5 7t36.5 21l131-76q-1-6-1-12 0-50 35-85t85-35q50 0 85 35t35 85q0 50-35 85t-85 35q-23 0-43.5-7T590-656l-131 76q1 6 1 12t-1 12l131 76q16-14 36.5-21t43.5-7q50 0 85 35t35 85q0 50-35 85t-85 35Z",
    "icon-code": "M320-240 80-480l240-240 57 57-184 184 183 183-56 56Zm320 0-57-57 184-184-183-183 56-56 240 240-240 240Z",
    "icon-zoom-reset": "M120-120v-240h80v104l124-124 56 56-124 124h104v80H120Zm480 0v-80h104L580-324l56-56 124 124v-104h80v240H600ZM324-580 200-704v104h-80v-240h240v80H256l124 124-56 56Zm312 0-56-56 124-124H600v-80h240v240h-80v-104L636-580Z",
    "icon-visibility-off": "m644-428-58-58q9-47-27-88t-93-32l-58-58q17-8 34.5-12t37.5-4q75 0 127.5 52.5T660-500q0 20-4 37.5T644-428Zm128 126-58-56q38-29 67.5-63.5T832-500q-50-101-143.5-160.5T480-720q-29 0-57 4t-55 12l-62-62q41-17 84-25.5t90-8.5q151 0 269 83.5T920-500q-23 59-60.5 109.5T772-302Zm20 246L624-222q-35 11-70.5 16.5T480-200q-151 0-269-83.5T40-500q21-53 53-98.5t73-81.5L56-792l56-56 736 736-56 56ZM222-624q-29 26-53 57t-41 67q50 101 143.5 160.5T480-280q20 0 39-2.5t39-5.5l-36-38q-11 3-21 4.5t-21 1.5q-75 0-127.5-52.5T300-500q0-11 1.5-21t4.5-21l-84-82Zm319 93Zm-151 75Z",
    "icon-zoom-in": "M784-120 532-372q-30 24-69 38t-83 14q-109 0-184.5-75.5T120-580q0-109 75.5-184.5T380-840q109 0 184.5 75.5T640-580q0 44-14 83t-38 69l252 252-56 56ZM380-400q75 0 127.5-52.5T560-580q0-75-52.5-127.5T380-760q-75 0-127.5 52.5T200-580q0 75 52.5 127.5T380-400Zm-40-60v-80h-80v-80h80v-80h80v80h80v80h-80v80h-80Z",
    "icon-zoom-out": "M784-120 532-372q-30 24-69 38t-83 14q-109 0-184.5-75.5T120-580q0-109 75.5-184.5T380-840q109 0 184.5 75.5T640-580q0 44-14 83t-38 69l252 252-56 56ZM380-400q75 0 127.5-52.5T560-580q0-75-52.5-127.5T380-760q-75 0-127.5 52.5T200-580q0 75 52.5 127.5T380-400ZM280-540v-80h200v80H280Z"
  };

  const state = {
    root: null,
    allNodes: [],
    nodeById: new Map(),
    selectedNode: null,
    hoveredNode: null,
    zoomRoot: null,
    expandedIds: new Set(),
    ancestorIds: new Set(),
    descendantIds: new Set(),
    packageGroups: [],
    activePackage: null,
    hideGet: false,
    hideSet: false,
    copyIncludePackage: true,
    classItems: [],
    methodItems: [],
    excludedClasses: new Set(),
    excludedMethods: new Set(),
    openCombo: null,
    classComboQuery: "",
    methodComboQuery: "",
    visibleNodeCount: 0,
    searchQuery: "",
    searchMatchIds: new Set(),
    searchAncestorIds: new Set(),
    focusOnly: false,
    icicleZoom: 1,
    icicleScrollX: 0,
    icicleScrollY: 0,
    icicleContentWidth: 0,
    icicleContentHeight: 0,
    icicleHitRows: new Map(),
    lastSelectedRect: null,
    isDraggingCanvas: false,
    suppressNextCanvasClick: false,
    icicleRafId: 0,
    searchDebounceId: 0,
    inlineIconsActive: false,
    paletteCache: null,
    toastTimer: null
  };

  const dom = {};

  function qs(id) {
    return document.getElementById(id);
  }

  function initDom() {
    dom.rootSubtitle = qs("root-subtitle");
    dom.fileInput = qs("file-input");
    dom.searchInput = qs("search-input");
    dom.searchClear = qs("search-clear");
    dom.searchCount = qs("search-count");
    dom.btnHideGet = qs("btn-hide-get");
    dom.btnHideSet = qs("btn-hide-set");
    dom.btnExpandAll = qs("btn-expand-all");
    dom.btnCollapseAll = qs("btn-collapse-all");
    dom.btnReset = qs("btn-reset");
    dom.btnTheme = qs("btn-theme");
    dom.themeIconDark = qs("theme-icon-dark");
    dom.themeIconLight = qs("theme-icon-light");

    dom.statNodes = qs("stat-nodes");
    dom.statDepth = qs("stat-depth");
    dom.statClasses = qs("stat-classes");
    dom.statPackages = qs("stat-packages");

    dom.comboClass = qs("combo-class");
    dom.btnComboClass = qs("btn-combo-class");
    dom.comboClassCount = qs("combo-class-count");
    dom.panelComboClass = qs("panel-combo-class");
    dom.searchComboClass = qs("search-combo-class");
    dom.clearComboClass = qs("clear-combo-class");
    dom.btnClassSelectAll = qs("btn-class-select-all");
    dom.btnClassClearAll = qs("btn-class-clear-all");
    dom.infoComboClass = qs("info-combo-class");
    dom.listComboClass = qs("list-combo-class");

    dom.comboMethod = qs("combo-method");
    dom.btnComboMethod = qs("btn-combo-method");
    dom.comboMethodCount = qs("combo-method-count");
    dom.panelComboMethod = qs("panel-combo-method");
    dom.searchComboMethod = qs("search-combo-method");
    dom.clearComboMethod = qs("clear-combo-method");
    dom.btnMethodSelectAll = qs("btn-method-select-all");
    dom.btnMethodClearAll = qs("btn-method-clear-all");
    dom.infoComboMethod = qs("info-combo-method");
    dom.listComboMethod = qs("list-combo-method");

    dom.emptyState = qs("empty-state");
    dom.workbench = qs("workbench");
    dom.iciclePane = qs("icicle-pane");
    dom.canvasWrap = qs("canvas-wrap");
    dom.canvas = qs("icicle-canvas");
    dom.ctx = dom.canvas.getContext("2d");
    dom.tooltip = qs("canvas-tooltip");
    dom.icicleFilterBadge = qs("icicle-filter-badge");
    dom.zoomIndicator = qs("zoom-indicator");
    dom.btnZoomOut = qs("btn-zoom-out");
    dom.icicleZoomSlider = qs("icicle-zoom-slider");
    dom.btnZoomIn = qs("btn-zoom-in");
    dom.btnZoomLabel = qs("btn-zoom-label");
    dom.btnZoomReset = qs("btn-zoom-reset");
    dom.packageLegend = qs("package-legend");

    dom.resizerH = qs("resizer-h");
    dom.resizerV = qs("resizer-v");
    dom.splitBottom = qs("split-bottom");
    dom.treePane = qs("tree-pane");
    dom.treeCount = qs("tree-count");
    dom.chkFocusOnly = qs("chk-focus-only");
    dom.treeContainer = qs("tree-container");

    dom.btnCopyPkg = qs("btn-copy-pkg");
    dom.copyPkgLabel = qs("copy-pkg-label");
    dom.btnCopyCurrent = qs("btn-copy-current");
    dom.btnCopyAncestors = qs("btn-copy-ancestors");
    dom.btnCopyDescendants = qs("btn-copy-descendants");
    dom.detailPkgBadge = qs("detail-pkg-badge");
    dom.detailMethod = qs("detail-method");
    dom.detailClass = qs("detail-class");
    dom.detailCaller = qs("detail-caller");
    dom.detailLines = qs("detail-lines");
    dom.detailViaLabel = qs("detail-via-label");
    dom.detailVia = qs("detail-via");
    dom.detailSubtree = qs("detail-subtree");
    dom.detailFlags = qs("detail-flags");
    dom.stackDepthLabel = qs("stack-depth-label");
    dom.callStackList = qs("call-stack-list");

    dom.dropOverlay = qs("drop-overlay");
    dom.toast = qs("toast");
  }

  /* --------------------------------------------------------------------------
     Icon Sprite Helper (jsf.svg on HTTP, seamless inline fallback on file://)
     -------------------------------------------------------------------------- */
  function getSpriteHref(iconId) {
    if (state.inlineIconsActive) {
      return "#" + iconId;
    }
    const sprite = document.body.dataset.iconSprite || "jsf.svg";
    return sprite + "#" + iconId;
  }

  function createIconSvg(iconId, extraClass) {
    const svgNS = "http://www.w3.org/2000/svg";
    const svg = document.createElementNS(svgNS, "svg");
    svg.setAttribute("class", extraClass ? "icon " + extraClass : "icon");
    svg.setAttribute("aria-hidden", "true");
    const use = document.createElementNS(svgNS, "use");
    use.setAttribute("href", getSpriteHref(iconId));
    svg.appendChild(use);
    return svg;
  }

  function activateInlineIconFallback() {
    if (state.inlineIconsActive) return;
    state.inlineIconsActive = true;
    const svgNS = "http://www.w3.org/2000/svg";
    const sprite = document.createElementNS(svgNS, "svg");
    sprite.setAttribute("style", "display:none");
    sprite.setAttribute("aria-hidden", "true");
    for (const id of Object.keys(FALLBACK_ICONS)) {
      const sym = document.createElementNS(svgNS, "symbol");
      sym.setAttribute("id", id);
      sym.setAttribute("viewBox", "0 -960 960 960");
      const path = document.createElementNS(svgNS, "path");
      path.setAttribute("d", FALLBACK_ICONS[id]);
      sym.appendChild(path);
      sprite.appendChild(sym);
    }
    document.body.insertBefore(sprite, document.body.firstChild);

    // Rewrite existing <use href="jsf.svg#icon-..."> to local "#icon-..."
    const uses = document.querySelectorAll("svg use");
    for (const u of uses) {
      const href = u.getAttribute("href") || "";
      const hashIdx = href.indexOf("#");
      if (hashIdx >= 0) {
        u.setAttribute("href", href.slice(hashIdx));
      }
    }
  }

  function setupIconSprite() {
    if (window.location.protocol === "file:") {
      activateInlineIconFallback();
      return;
    }
    const spriteUrl = document.body.dataset.iconSprite || "jsf.svg";
    fetch(spriteUrl, { method: "HEAD" }).then(function (res) {
      if (!res.ok) activateInlineIconFallback();
    }).catch(function () {
      activateInlineIconFallback();
    });
  }

  /* --------------------------------------------------------------------------
     Theme & Grouped 100 / 200 / 300 Palette Management
     -------------------------------------------------------------------------- */
  function readCssVar(styles, name) {
    return styles.getPropertyValue(name).trim();
  }

  function refreshPaletteCache() {
    const styles = getComputedStyle(document.documentElement);
    const groups = [];
    for (let i = 0; i < GROUP_COUNT; i++) {
      groups.push({
        t100: readCssVar(styles, "--g" + i + "-100"),
        t200: readCssVar(styles, "--g" + i + "-200"),
        t300: readCssVar(styles, "--g" + i + "-300"),
        text300: readCssVar(styles, "--g" + i + "-text-300")
      });
    }
    state.paletteCache = {
      bgCanvas: readCssVar(styles, "--bg-canvas"),
      border: readCssVar(styles, "--border"),
      borderStrong: readCssVar(styles, "--border-strong"),
      textPrimary: readCssVar(styles, "--text-primary"),
      textSecondary: readCssVar(styles, "--text-secondary"),
      textMuted: readCssVar(styles, "--text-muted"),
      danger: readCssVar(styles, "--danger"),
      warn: readCssVar(styles, "--warn"),
      focusRing: readCssVar(styles, "--node-focus-ring"),
      dimmedOpacity: parseFloat(readCssVar(styles, "--node-dimmed-opacity")) || 0.28,
      groups: groups
    };
  }

  function applyTheme(theme) {
    document.documentElement.setAttribute("data-theme", theme);
    const isDark = theme === "dark";
    dom.themeIconDark.classList.toggle("hidden", !isDark);
    dom.themeIconLight.classList.toggle("hidden", isDark);
    try {
      localStorage.setItem(THEME_STORAGE_KEY, theme);
    } catch (e) {
      // ignore storage restrictions
    }
    refreshPaletteCache();
    if (state.root) {
      renderPackageLegend();
      renderIcicle();
      renderInspector();
      if (state.openCombo) renderComboList(state.openCombo);
    }
  }

  function initTheme() {
    let saved = null;
    try {
      saved = localStorage.getItem(THEME_STORAGE_KEY);
    } catch (e) {
      saved = null;
    }
    if (saved === "light" || saved === "dark") {
      applyTheme(saved);
    } else {
      const prefersLight = window.matchMedia && window.matchMedia("(prefers-color-scheme: light)").matches;
      applyTheme(prefersLight ? "light" : "dark");
    }
  }

  /* --------------------------------------------------------------------------
     JSON Parsing & Tree Indexing
     -------------------------------------------------------------------------- */
  function extractPackageName(fqn) {
    if (!fqn) return "(default)";
    const lastDot = fqn.lastIndexOf(".");
    return lastDot > 0 ? fqn.slice(0, lastDot) : "(default)";
  }

  function extractSimpleClass(fqn) {
    if (!fqn) return "";
    const lastDot = fqn.lastIndexOf(".");
    return lastDot >= 0 ? fqn.slice(lastDot + 1) : fqn;
  }

  function computeCommonPackagePrefix(pkgSet) {
    const pkgs = Array.from(pkgSet).filter(function (p) { return p !== "(default)"; });
    if (pkgs.length === 0) return "";
    let parts = pkgs[0].split(".");
    for (let i = 1; i < pkgs.length; i++) {
      const cur = pkgs[i].split(".");
      let j = 0;
      while (j < parts.length && j < cur.length && parts[j] === cur[j]) {
        j++;
      }
      parts = parts.slice(0, j);
      if (parts.length === 0) break;
    }
    return parts.join(".");
  }

  function deriveGroupLabel(pkgName, commonPrefix) {
    if (!pkgName || pkgName === "(default)") return "(default)";
    if (!commonPrefix) {
      const segs = pkgName.split(".");
      return segs[segs.length - 1];
    }
    if (pkgName === commonPrefix) {
      const segs = commonPrefix.split(".");
      return segs[segs.length - 1];
    }
    if (pkgName.startsWith(commonPrefix + ".")) {
      const rest = pkgName.slice(commonPrefix.length + 1);
      return rest.split(".")[0];
    }
    const segs = pkgName.split(".");
    return segs[segs.length - 1];
  }

  function loadJsonData(data, fileName) {
    if (!data || typeof data !== "object" || !data.root || !Array.isArray(data.calls)) {
      throw new Error("유효한 java-source-finder JSON 형식이 아닙니다 (root / calls 필드 필요).");
    }

    let nextId = 1;
    const allNodes = [];
    const nodeById = new Map();
    const classSet = new Set();
    const pkgSet = new Set();
    let maxDepth = 0;

    function buildCallNode(raw, parent, depth) {
      const id = nextId++;
      const cls = raw.toClass || "";
      const pkg = extractPackageName(cls);
      classSet.add(cls);
      pkgSet.add(pkg);
      if (depth > maxDepth) maxDepth = depth;

      const node = {
        id: id,
        parent: parent,
        depth: depth,
        isRoot: false,
        className: cls,
        simpleClass: extractSimpleClass(cls),
        packageName: pkg,
        packageGroup: "",
        groupIndex: 0,
        methodName: raw.toMethod || "",
        searchText: (cls + "." + (raw.toMethod || "")).toLowerCase(),
        signature: (raw.toMethod || "") + "()",
        fromClass: raw.fromClass || "",
        fromMethod: raw.fromMethod || "",
        callMethodLines: Array.isArray(raw.callMethodLines) ? raw.callMethodLines : [],
        viaInterface: raw.viaInterface || null,
        recursive: Boolean(raw.recursive),
        truncated: Boolean(raw.truncated),
        filePath: null,
        declarationLine: null,
        children: [],
        subtreeSize: 1,
        maxSubtreeDepth: depth,
        visibleSubtreeSize: 1,
        visibleMaxDepth: depth,
        visibleDirectChildren: 0
      };

      allNodes.push(node);
      nodeById.set(id, node);

      const rawChildren = Array.isArray(raw.children) ? raw.children : [];
      for (let i = 0; i < rawChildren.length; i++) {
        const child = buildCallNode(rawChildren[i], node, depth + 1);
        node.children.push(child);
        node.subtreeSize += child.subtreeSize;
        if (child.maxSubtreeDepth > node.maxSubtreeDepth) {
          node.maxSubtreeDepth = child.maxSubtreeDepth;
        }
      }
      return node;
    }

    const rootClass = data.root.className || "";
    const rootPkg = extractPackageName(rootClass);
    classSet.add(rootClass);
    pkgSet.add(rootPkg);

    const rootNode = {
      id: nextId++,
      parent: null,
      depth: 0,
      isRoot: true,
      className: rootClass,
      simpleClass: extractSimpleClass(rootClass),
      packageName: rootPkg,
      packageGroup: "",
      groupIndex: 0,
      methodName: data.root.methodName || "",
      searchText: (rootClass + "." + (data.root.methodName || "")).toLowerCase(),
      signature: data.root.signature || ((data.root.methodName || "") + "()"),
      fromClass: null,
      fromMethod: null,
      callMethodLines: data.root.declarationLine > 0 ? [data.root.declarationLine] : [],
      viaInterface: null,
      recursive: false,
      truncated: false,
      filePath: data.root.filePath || null,
      declarationLine: data.root.declarationLine || null,
      children: [],
      subtreeSize: 1,
      maxSubtreeDepth: 0,
      visibleSubtreeSize: 1,
      visibleMaxDepth: 0,
      visibleDirectChildren: 0
    };

    allNodes.push(rootNode);
    nodeById.set(rootNode.id, rootNode);

    for (let i = 0; i < data.calls.length; i++) {
      const child = buildCallNode(data.calls[i], rootNode, 1);
      rootNode.children.push(child);
      rootNode.subtreeSize += child.subtreeSize;
      if (child.maxSubtreeDepth > rootNode.maxSubtreeDepth) {
        rootNode.maxSubtreeDepth = child.maxSubtreeDepth;
      }
    }

    // Assign package group labels & stable color indices (ordered by node frequency)
    const commonPrefix = computeCommonPackagePrefix(pkgSet);
    const groupCounts = new Map();
    for (let i = 0; i < allNodes.length; i++) {
      const n = allNodes[i];
      n.packageGroup = deriveGroupLabel(n.packageName, commonPrefix);
      groupCounts.set(n.packageGroup, (groupCounts.get(n.packageGroup) || 0) + 1);
    }

    const sortedGroups = Array.from(groupCounts.entries()).sort(function (a, b) {
      return b[1] - a[1];
    });
    const groupIndexMap = new Map();
    const packageGroups = [];
    for (let i = 0; i < sortedGroups.length; i++) {
      const name = sortedGroups[i][0];
      const count = sortedGroups[i][1];
      const idx = i % GROUP_COUNT;
      groupIndexMap.set(name, idx);
      packageGroups.push({ name: name, count: count, visibleCount: count, groupIndex: idx });
    }
    for (let i = 0; i < allNodes.length; i++) {
      allNodes[i].groupIndex = groupIndexMap.get(allNodes[i].packageGroup) || 0;
    }

    // Build frequency-sorted class & method filter lists
    const classAgg = new Map();
    const methodAgg = new Map();
    for (let i = 0; i < allNodes.length; i++) {
      const n = allNodes[i];
      let cEntry = classAgg.get(n.className);
      if (!cEntry) {
        cEntry = {
          key: n.className,
          label: n.simpleClass,
          fqn: n.className,
          searchText: (n.simpleClass + " " + n.className).toLowerCase(),
          count: 0,
          filterableCount: 0,
          groupIndex: n.groupIndex
        };
        classAgg.set(n.className, cEntry);
      }
      cEntry.count++;
      if (!n.isRoot) cEntry.filterableCount++;

      let mEntry = methodAgg.get(n.methodName);
      if (!mEntry) {
        mEntry = {
          key: n.methodName,
          label: n.methodName,
          searchText: n.methodName.toLowerCase(),
          count: 0,
          filterableCount: 0,
          activeCount: 0,
          disabledReason: ""
        };
        methodAgg.set(n.methodName, mEntry);
      }
      mEntry.count++;
      if (!n.isRoot) mEntry.filterableCount++;
    }

    const sortByFreq = function (a, b) {
      if (b.count !== a.count) return b.count - a.count;
      return a.label.localeCompare(b.label);
    };
    const classItems = Array.from(classAgg.values()).sort(sortByFreq);
    const methodItems = Array.from(methodAgg.values()).sort(sortByFreq);

    // Reset state
    state.root = rootNode;
    state.allNodes = allNodes;
    state.nodeById = nodeById;
    state.selectedNode = rootNode;
    state.hoveredNode = null;
    state.zoomRoot = rootNode;
    state.packageGroups = packageGroups;
    state.activePackage = null;
    state.hideGet = false;
    state.hideSet = false;
    state.classItems = classItems;
    state.methodItems = methodItems;
    state.excludedClasses.clear();
    state.excludedMethods.clear();
    state.classComboQuery = "";
    state.methodComboQuery = "";
    closeAllCombos();
    state.searchQuery = "";
    state.searchMatchIds = new Set();
    state.searchAncestorIds = new Set();
    state.focusOnly = false;
    state.icicleZoom = 1;
    state.icicleScrollX = 0;
    state.icicleScrollY = 0;
    state.lastSelectedRect = null;
    state.expandedIds = new Set();

    // Auto-expand root (and depth 1 if tree is moderate)
    state.expandedIds.add(rootNode.id);
    if (allNodes.length <= 250) {
      for (let i = 0; i < rootNode.children.length; i++) {
        state.expandedIds.add(rootNode.children[i].id);
      }
    }

    recomputeMethodAvailability();
    recomputeVisibleMetrics();
    recomputeSelectionSets();

    // Update UI controls
    dom.rootSubtitle.textContent =
      (fileName ? fileName + " · " : "") + rootNode.simpleClass + "." + rootNode.signature;
    dom.statPackages.textContent = String(packageGroups.length);

    dom.searchInput.disabled = false;
    dom.searchInput.value = "";
    dom.searchClear.classList.add("hidden");
    dom.searchCount.classList.add("hidden");
    dom.btnHideGet.disabled = false;
    dom.btnHideSet.disabled = false;
    dom.btnComboClass.disabled = false;
    dom.btnComboMethod.disabled = false;
    dom.searchComboClass.value = "";
    dom.searchComboMethod.value = "";
    dom.clearComboClass.classList.add("hidden");
    dom.clearComboMethod.classList.add("hidden");
    updateMethodFilterButtons();
    updateComboTriggers();
    dom.btnExpandAll.disabled = false;
    dom.btnCollapseAll.disabled = false;
    dom.btnReset.disabled = false;
    dom.chkFocusOnly.checked = false;

    dom.emptyState.classList.add("hidden");
    dom.workbench.classList.remove("hidden");

    refreshPaletteCache();
    updateIcicleFilterUi();
    renderPackageLegend();
    updateZoomUi();
    renderAll();
    showToast("로드 완료: " + allNodes.length.toLocaleString() + "개 노드 (최대 깊이 " + maxDepth + ")");
  }

  /* --------------------------------------------------------------------------
     get / set Method Visibility Filter & Dynamic Visible Metrics
     -------------------------------------------------------------------------- */
  function isHiddenByMethodFilter(node) {
    if (!node || node.isRoot) return false;
    const name = node.methodName || "";
    if (state.hideGet && /^get/i.test(name)) return true;
    if (state.hideSet && /^set/i.test(name)) return true;
    if (state.excludedClasses.has(node.className)) return true;
    if (state.excludedMethods.has(name)) return true;
    return false;
  }

  function isNodeOrAncestorHidden(node) {
    let cur = node;
    while (cur) {
      if (isHiddenByMethodFilter(cur)) return true;
      cur = cur.parent;
    }
    return false;
  }

  function nearestVisibleNode(node) {
    let cur = node;
    while (cur && isNodeOrAncestorHidden(cur)) {
      cur = cur.parent;
    }
    return cur || state.root;
  }

  function recomputeVisibleMetrics() {
    if (!state.root) return;
    const visibleClasses = new Set();
    const visibleGroupCounts = new Map();
    let maxVisDepth = 0;

    function calc(node) {
      if (isHiddenByMethodFilter(node)) {
        node.visibleSubtreeSize = 0;
        node.visibleMaxDepth = node.depth;
        node.visibleDirectChildren = 0;
        return 0;
      }
      visibleClasses.add(node.className);
      visibleGroupCounts.set(node.packageGroup, (visibleGroupCounts.get(node.packageGroup) || 0) + 1);
      if (node.depth > maxVisDepth) maxVisDepth = node.depth;

      let total = 1;
      let direct = 0;
      let deep = node.depth;
      for (let i = 0; i < node.children.length; i++) {
        const ch = node.children[i];
        const sz = calc(ch);
        if (sz > 0) {
          total += sz;
          direct++;
          if (ch.visibleMaxDepth > deep) deep = ch.visibleMaxDepth;
        }
      }
      node.visibleSubtreeSize = total;
      node.visibleDirectChildren = direct;
      node.visibleMaxDepth = deep;
      return total;
    }

    state.visibleNodeCount = calc(state.root);

    let visiblePkgCount = 0;
    for (let i = 0; i < state.packageGroups.length; i++) {
      const g = state.packageGroups[i];
      g.visibleCount = visibleGroupCounts.get(g.name) || 0;
      if (g.visibleCount > 0) {
        visiblePkgCount++;
      } else if (state.activePackage === g.name) {
        state.activePackage = null;
      }
    }

    dom.statNodes.textContent = state.visibleNodeCount.toLocaleString();
    dom.statDepth.textContent = String(maxVisDepth);
    dom.statClasses.textContent = visibleClasses.size.toLocaleString();
    dom.statPackages.textContent = String(visiblePkgCount);
  }

  function updateMethodFilterButtons() {
    dom.btnHideGet.setAttribute("aria-pressed", String(state.hideGet));
    dom.btnHideSet.setAttribute("aria-pressed", String(state.hideSet));
  }

  function updateIcicleFilterUi() {
    if (!state.root) {
      dom.icicleFilterBadge.classList.add("hidden");
      return;
    }
    const labels = [];
    if (state.hideGet) labels.push("get");
    if (state.hideSet) labels.push("set");
    if (state.excludedClasses.size > 0) labels.push("클래스(" + state.excludedClasses.size + ")");
    if (state.excludedMethods.size > 0) labels.push("메소드(" + state.excludedMethods.size + ")");
    if (labels.length === 0) {
      dom.icicleFilterBadge.classList.add("hidden");
      return;
    }
    const hiddenCount = Math.max(0, state.allNodes.length - state.visibleNodeCount);
    dom.icicleFilterBadge.textContent = labels.join("·") + " 숨김 (-" + hiddenCount.toLocaleString() + ")";
    dom.icicleFilterBadge.classList.remove("hidden");
  }

  /* --------------------------------------------------------------------------
     Searchable Checkbox Comboboxes (Class List / Method List)
     -------------------------------------------------------------------------- */
  function getComboMeta(kind) {
    if (kind === "class") {
      return {
        items: state.classItems,
        excluded: state.excludedClasses,
        query: state.classComboQuery,
        wrap: dom.comboClass,
        btn: dom.btnComboClass,
        countEl: dom.comboClassCount,
        panel: dom.panelComboClass,
        searchInput: dom.searchComboClass,
        clearBtn: dom.clearComboClass,
        selectAllBtn: dom.btnClassSelectAll,
        clearAllBtn: dom.btnClassClearAll,
        infoEl: dom.infoComboClass,
        listEl: dom.listComboClass,
        isClass: true
      };
    }
    return {
      items: state.methodItems,
      excluded: state.excludedMethods,
      query: state.methodComboQuery,
      wrap: dom.comboMethod,
      btn: dom.btnComboMethod,
      countEl: dom.comboMethodCount,
      panel: dom.panelComboMethod,
      searchInput: dom.searchComboMethod,
      clearBtn: dom.clearComboMethod,
      selectAllBtn: dom.btnMethodSelectAll,
      clearAllBtn: dom.btnMethodClearAll,
      infoEl: dom.infoComboMethod,
      listEl: dom.listComboMethod,
      isClass: false
    };
  }

  function recomputeMethodAvailability() {
    if (!state.root) return;
    const activeCounts = new Map();
    const activeByClassOnly = new Map();

    function walk(node, prunedByGetSet) {
      if (!node.isRoot) {
        if (state.excludedClasses.has(node.className)) return;
        const name = node.methodName || "";
        activeByClassOnly.set(name, (activeByClassOnly.get(name) || 0) + 1);

        const hitGetSet = (state.hideGet && /^get/i.test(name)) || (state.hideSet && /^set/i.test(name));
        if (prunedByGetSet || hitGetSet) {
          for (let i = 0; i < node.children.length; i++) {
            walk(node.children[i], true);
          }
          return;
        }
        activeCounts.set(name, (activeCounts.get(name) || 0) + 1);
      }
      for (let i = 0; i < node.children.length; i++) {
        walk(node.children[i], prunedByGetSet);
      }
    }
    walk(state.root, false);

    for (let i = 0; i < state.methodItems.length; i++) {
      const item = state.methodItems[i];
      if (item.filterableCount === 0) {
        item.activeCount = 0;
        item.disabledReason = "";
        continue;
      }
      const reachable = activeCounts.get(item.key) || 0;
      item.activeCount = reachable;
      if (state.hideGet && /^get/i.test(item.key)) {
        item.disabledReason = "get 숨김";
      } else if (state.hideSet && /^set/i.test(item.key)) {
        item.disabledReason = "set 숨김";
      } else if (reachable === 0) {
        item.disabledReason = (activeByClassOnly.get(item.key) || 0) === 0 ? "클래스 숨김" : "상위 숨김";
      } else {
        item.disabledReason = "";
      }
    }
  }

  function updateComboTrigger(kind) {
    const m = getComboMeta(kind);
    const total = m.items.length;
    let checkedCount = 0;
    let hasFilter = m.excluded.size > 0;

    if (m.isClass) {
      checkedCount = Math.max(0, total - m.excluded.size);
    } else {
      let disabledCount = 0;
      for (let i = 0; i < total; i++) {
        const item = m.items[i];
        if (item.filterableCount === 0) {
          checkedCount++;
        } else if (item.disabledReason) {
          disabledCount++;
        } else if (!m.excluded.has(item.key)) {
          checkedCount++;
        }
      }
      if (disabledCount > 0 || state.hideGet || state.hideSet) hasFilter = true;
    }

    m.countEl.textContent = total > 0 ? "(" + checkedCount + "/" + total + ")" : "";
    m.btn.classList.toggle("has-filter", hasFilter);
  }

  function updateComboTriggers() {
    updateComboTrigger("class");
    updateComboTrigger("method");
  }

  function closeAllCombos() {
    state.openCombo = null;
    dom.panelComboClass.classList.add("hidden");
    dom.panelComboMethod.classList.add("hidden");
    dom.btnComboClass.setAttribute("aria-expanded", "false");
    dom.btnComboMethod.setAttribute("aria-expanded", "false");
  }

  function toggleCombo(kind) {
    if (!state.root) return;
    const wasOpen = state.openCombo === kind;
    closeAllCombos();
    if (wasOpen) return;

    state.openCombo = kind;
    const m = getComboMeta(kind);
    m.panel.style.left = "0";
    m.panel.style.right = "auto";
    m.panel.classList.remove("hidden");
    m.btn.setAttribute("aria-expanded", "true");

    // Keep panel inside viewport horizontally
    const rect = m.panel.getBoundingClientRect();
    if (rect.right > window.innerWidth - 8) {
      m.panel.style.left = "auto";
      m.panel.style.right = "0";
    }

    renderComboList(kind);
    m.searchInput.focus();
  }

  function getFilteredComboItems(kind) {
    const m = getComboMeta(kind);
    const q = (m.query || "").trim().toLowerCase();
    if (!q) return m.items;
    const matched = [];
    for (let i = 0; i < m.items.length; i++) {
      if (m.items[i].searchText.indexOf(q) >= 0) {
        matched.push(m.items[i]);
      }
    }
    return matched;
  }

  function renderComboList(kind) {
    const m = getComboMeta(kind);
    const filtered = getFilteredComboItems(kind);
    const hasQuery = Boolean((m.query || "").trim());

    m.selectAllBtn.textContent = hasQuery ? "검색 선택" : "전체 선택";
    m.clearAllBtn.textContent = hasQuery ? "검색 해제" : "전체 해제";
    m.infoEl.textContent = hasQuery
      ? filtered.length + " / " + m.items.length
      : m.items.length + "개 (빈도순)";

    const frag = document.createDocumentFragment();
    if (filtered.length === 0) {
      const empty = document.createElement("div");
      empty.className = "combo-empty";
      empty.textContent = "검색 결과가 없습니다.";
      frag.appendChild(empty);
    } else {
      for (let i = 0; i < filtered.length; i++) {
        const item = filtered[i];
        const rootOnly = item.filterableCount === 0;
        const disabledReason = !m.isClass ? (item.disabledReason || "") : "";
        const disabledByFilter = Boolean(disabledReason);
        const isDisabled = rootOnly || disabledByFilter;
        const isChecked = rootOnly ? true : (!disabledByFilter && !m.excluded.has(item.key));

        const row = document.createElement("label");
        row.className = "combo-item" + (isDisabled ? " is-disabled" : "");
        row.title = m.isClass
          ? item.fqn
          : (disabledByFilter ? item.label + "() — " + disabledReason + "으로 비활성화됨" : item.label + "()");

        const cb = document.createElement("input");
        cb.type = "checkbox";
        cb.checked = isChecked;
        cb.disabled = isDisabled;
        cb.setAttribute("data-key", item.key);
        row.appendChild(cb);

        if (m.isClass && state.paletteCache) {
          const dot = document.createElement("span");
          dot.className = "pkg-dot";
          dot.style.background = state.paletteCache.groups[item.groupIndex].t300;
          row.appendChild(dot);
        }

        const label = document.createElement("span");
        label.className = "combo-item-label mono";
        label.textContent = m.isClass ? item.label : item.label + "()";
        row.appendChild(label);

        if (rootOnly) {
          const tag = document.createElement("span");
          tag.className = "combo-root-tag";
          tag.textContent = "ROOT";
          row.appendChild(tag);
        } else if (disabledByFilter) {
          const tag = document.createElement("span");
          tag.className = "combo-muted-tag";
          tag.textContent = disabledReason;
          row.appendChild(tag);
        }

        const meta = document.createElement("span");
        meta.className = "combo-item-meta mono";
        if (m.isClass || rootOnly) {
          meta.textContent = String(item.count);
        } else {
          const rootHits = item.count - item.filterableCount;
          meta.textContent = String(disabledByFilter ? 0 : item.activeCount + rootHits);
        }
        row.appendChild(meta);

        frag.appendChild(row);
      }
    }

    m.listEl.innerHTML = "";
    m.listEl.appendChild(frag);
  }

  function batchSetComboItems(kind, shouldCheck) {
    const m = getComboMeta(kind);
    const targetItems = getFilteredComboItems(kind);
    for (let i = 0; i < targetItems.length; i++) {
      const item = targetItems[i];
      if (item.filterableCount === 0) continue;
      if (!m.isClass && item.disabledReason) continue;
      if (shouldCheck) {
        m.excluded.delete(item.key);
      } else {
        m.excluded.add(item.key);
      }
    }
    if (kind === "class") {
      recomputeMethodAvailability();
      updateComboTrigger("method");
    }
    updateComboTrigger(kind);
    renderComboList(kind);
    applyMethodFilters();
  }

  function applyMethodFilters() {
    if (!state.root) return;
    state.hoveredNode = null;
    dom.tooltip.classList.add("hidden");
    updateMethodFilterButtons();
    recomputeVisibleMetrics();
    updateIcicleFilterUi();
    renderPackageLegend();

    if (state.zoomRoot && isNodeOrAncestorHidden(state.zoomRoot)) {
      state.zoomRoot = nearestVisibleNode(state.zoomRoot);
      state.icicleScrollY = 0;
      updateZoomUi();
    }
    if (state.selectedNode && isNodeOrAncestorHidden(state.selectedNode)) {
      state.selectedNode = nearestVisibleNode(state.selectedNode);
    }
    recomputeSelectionSets();

    if (state.searchQuery) {
      applySearch(state.searchQuery);
      renderInspector();
    } else {
      renderAll();
    }
  }

  /* --------------------------------------------------------------------------
     Selection, Path Sets & State Classification (DIMMED / 100 / 200 / 300)
     -------------------------------------------------------------------------- */
  function recomputeSelectionSets() {
    state.ancestorIds = new Set();
    state.descendantIds = new Set();
    if (!state.selectedNode) return;

    let cur = state.selectedNode.parent;
    while (cur) {
      state.ancestorIds.add(cur.id);
      cur = cur.parent;
    }

    function collectDesc(node) {
      for (let i = 0; i < node.children.length; i++) {
        const ch = node.children[i];
        if (isHiddenByMethodFilter(ch)) continue;
        state.descendantIds.add(ch.id);
        collectDesc(ch);
      }
    }
    collectDesc(state.selectedNode);
  }

  function getNodeVisualState(node) {
    // Package chip filter overrides unrelated packages into dimmed
    if (state.activePackage && node.packageGroup !== state.activePackage) {
      if (state.selectedNode && node.id === state.selectedNode.id) return "current";
      if (state.ancestorIds.has(node.id)) return "selected";
      return "dimmed";
    }

    // Search filter dims non-matching branches unless selected
    if (state.searchQuery) {
      if (state.selectedNode && node.id === state.selectedNode.id) return "current";
      if (state.ancestorIds.has(node.id)) return "selected";
      if (state.searchMatchIds.has(node.id)) return "selectable";
      if (state.searchAncestorIds.has(node.id)) return "selectable";
      return "dimmed";
    }

    if (!state.selectedNode) {
      return "selectable";
    }
    if (node.id === state.selectedNode.id) {
      return "current";     // 300
    }
    if (state.ancestorIds.has(node.id)) {
      return "selected";    // 200 (Selected path from root to current)
    }
    if (state.descendantIds.has(node.id)) {
      return "selectable";  // 100 (Selectable child/descendant candidates)
    }
    return "dimmed";        // DIMMED (Unrelated branches)
  }

  function getPathToNode(node) {
    const path = [];
    let cur = node;
    while (cur) {
      path.push(cur);
      cur = cur.parent;
    }
    path.reverse();
    return path;
  }

  function selectNode(node, options) {
    const opts = options || {};
    state.selectedNode = node || state.root;
    recomputeSelectionSets();

    // Ensure all ancestors are expanded so the selected node is visible in the tree
    let expandedChanged = false;
    let cur = state.selectedNode ? state.selectedNode.parent : null;
    while (cur) {
      if (!state.expandedIds.has(cur.id)) {
        state.expandedIds.add(cur.id);
        expandedChanged = true;
      }
      cur = cur.parent;
    }

    scheduleIcicleRender();
    if (expandedChanged || state.focusOnly) {
      renderTree();
    } else {
      updateTreeVisualStates();
    }
    renderInspector();

    if (opts.scrollTree && state.selectedNode) {
      const row = dom.treeContainer.querySelector('[data-node-id="' + state.selectedNode.id + '"]');
      if (row) {
        row.scrollIntoView({ block: "nearest", behavior: "smooth" });
      }
    }
  }

  const ICICLE_MIN_ZOOM = 1;
  const ICICLE_MAX_ZOOM = 12;

  function sliderToZoom(sliderVal) {
    const t = Math.max(0, Math.min(100, Number(sliderVal) || 0)) / 100;
    return Math.pow(ICICLE_MAX_ZOOM, t);
  }

  function zoomToSlider(zoom) {
    const clamped = Math.max(ICICLE_MIN_ZOOM, Math.min(ICICLE_MAX_ZOOM, zoom));
    return Math.round((Math.log(clamped) / Math.log(ICICLE_MAX_ZOOM)) * 100);
  }

  function setIcicleZoom(nextZoom, anchorClientX) {
    if (!state.root) return;
    const clamped = Math.max(ICICLE_MIN_ZOOM, Math.min(ICICLE_MAX_ZOOM, nextZoom));
    const wrapRect = dom.canvasWrap.getBoundingClientRect();
    const wrapW = Math.max(100, Math.floor(wrapRect.width));
    const baseW = Math.max(40, wrapW - ICICLE_PAD_X * 2);

    const oldContentW = baseW * state.icicleZoom;
    const newContentW = baseW * clamped;

    let anchorX = wrapW / 2;
    if (typeof anchorClientX === "number") {
      anchorX = Math.max(0, Math.min(wrapW, anchorClientX - wrapRect.left));
    } else if (state.lastSelectedRect &&
               state.lastSelectedRect.x2 >= 0 &&
               state.lastSelectedRect.x <= wrapW) {
      const visLeft = Math.max(0, state.lastSelectedRect.x);
      const visRight = Math.min(wrapW, state.lastSelectedRect.x2);
      anchorX = (visLeft + visRight) / 2;
    }

    const ratio = oldContentW > 0
      ? (anchorX - ICICLE_PAD_X + state.icicleScrollX) / oldContentW
      : 0;
    const maxScrollX = Math.max(0, newContentW - baseW);

    state.icicleZoom = clamped;
    state.icicleScrollX = Math.max(0, Math.min(maxScrollX, ratio * newContentW - (anchorX - ICICLE_PAD_X)));
    if (clamped <= 1.001) {
      state.icicleZoom = 1;
      state.icicleScrollX = 0;
    }

    updateZoomUi();
    scheduleIcicleRender();
  }

  function setZoomRoot(node) {
    if (!state.root) return;
    state.zoomRoot = node || state.root;
    state.icicleZoom = 1;
    state.icicleScrollX = 0;
    state.icicleScrollY = 0;
    state.lastSelectedRect = null;
    updateZoomUi();
    renderIcicle();
  }

  function updateZoomUi() {
    const subtreeZoomed = state.zoomRoot && state.root && state.zoomRoot.id !== state.root.id;
    const scaleZoomed = state.icicleZoom > 1.001;
    const anyZoomed = Boolean(subtreeZoomed || scaleZoomed);

    dom.btnZoomReset.classList.toggle("hidden", !anyZoomed);
    dom.zoomIndicator.classList.toggle("hidden", !subtreeZoomed);
    if (subtreeZoomed) {
      dom.zoomIndicator.textContent = "Zoom: " + state.zoomRoot.simpleClass + "." + state.zoomRoot.methodName;
    }

    const pct = Math.round(state.icicleZoom * 100);
    dom.icicleZoomSlider.value = String(zoomToSlider(state.icicleZoom));
    dom.btnZoomLabel.textContent = pct + "%";
    dom.btnZoomLabel.classList.toggle("is-zoomed", scaleZoomed);
    dom.btnZoomOut.disabled = !scaleZoomed;
    dom.btnZoomIn.disabled = state.icicleZoom >= ICICLE_MAX_ZOOM - 0.01;
  }

  /* --------------------------------------------------------------------------
     Package Group Chips Legend
     -------------------------------------------------------------------------- */
  function renderPackageLegend() {
    dom.packageLegend.innerHTML = "";
    if (!state.paletteCache) return;
    for (let i = 0; i < state.packageGroups.length; i++) {
      const g = state.packageGroups[i];
      if (g.visibleCount <= 0) continue;
      const pal = state.paletteCache.groups[g.groupIndex];
      const chip = document.createElement("button");
      chip.type = "button";
      chip.className = "pkg-chip" + (state.activePackage === g.name ? " active" : "");
      chip.title = g.name + " (" + g.visibleCount + "개 표시 / 전체 " + g.count + "개) — 클릭하여 그룹 강조 토글";

      const dot = document.createElement("span");
      dot.className = "pkg-dot";
      dot.style.background = pal.t300;
      chip.appendChild(dot);

      const label = document.createElement("span");
      label.textContent = g.name + " (" + g.visibleCount + ")";
      chip.appendChild(label);

      chip.addEventListener("click", function () {
        state.activePackage = state.activePackage === g.name ? null : g.name;
        renderPackageLegend();
        scheduleIcicleRender();
        updateTreeVisualStates();
      });
      dom.packageLegend.appendChild(chip);
    }
  }

  /* --------------------------------------------------------------------------
     Top Pane: Icicle / Flame Call Map (HiDPI HTML Canvas)
     -------------------------------------------------------------------------- */
  const ICICLE_PAD_X = 10;
  const ICICLE_PAD_Y = 10;
  const ICICLE_ROW_H = 30;
  const ICICLE_ROW_GAP = 3;
  const ICICLE_ROW_PITCH = ICICLE_ROW_H + ICICLE_ROW_GAP;

  function clipMonospaceText(text, maxW, charW) {
    if (maxW <= 8 || charW <= 0) return "";
    const maxChars = Math.floor(maxW / charW);
    if (maxChars <= 0) return "";
    if (text.length <= maxChars) return text;
    return maxChars <= 1 ? "…" : text.slice(0, maxChars - 1) + "…";
  }

  function scheduleIcicleRender() {
    if (state.icicleRafId) return;
    state.icicleRafId = window.requestAnimationFrame(function () {
      state.icicleRafId = 0;
      renderIcicle();
    });
  }

  function roundRectPath(ctx, x, y, w, h, r) {
    const rad = Math.min(r, w / 2, h / 2);
    ctx.beginPath();
    ctx.moveTo(x + rad, y);
    ctx.arcTo(x + w, y, x + w, y + h, rad);
    ctx.arcTo(x + w, y + h, x, y + h, rad);
    ctx.arcTo(x, y + h, x, y, rad);
    ctx.arcTo(x, y, x + w, y, rad);
    ctx.closePath();
  }

  function renderIcicle() {
    if (!state.root || !state.paletteCache) return;

    const wrapRect = dom.canvasWrap.getBoundingClientRect();
    const w = Math.max(100, Math.floor(wrapRect.width));
    const h = Math.max(80, Math.floor(wrapRect.height));
    const dpr = window.devicePixelRatio || 1;

    if (dom.canvas.width !== Math.round(w * dpr) || dom.canvas.height !== Math.round(h * dpr)) {
      dom.canvas.width = Math.round(w * dpr);
      dom.canvas.height = Math.round(h * dpr);
    }

    const ctx = dom.ctx;
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);

    const pal = state.paletteCache;
    ctx.fillStyle = pal.bgCanvas;
    ctx.fillRect(0, 0, w, h);

    const zoomNode = state.zoomRoot || state.root;
    const baseDepth = zoomNode.depth;
    const levels = (zoomNode.visibleMaxDepth - baseDepth) + 1;

    const baseRootW = Math.max(40, w - ICICLE_PAD_X * 2);
    const zoomedRootW = baseRootW * state.icicleZoom;
    state.icicleContentWidth = zoomedRootW + ICICLE_PAD_X * 2;

    const maxScrollX = Math.max(0, zoomedRootW - baseRootW);
    if (state.icicleScrollX > maxScrollX) state.icicleScrollX = maxScrollX;
    if (state.icicleScrollX < 0) state.icicleScrollX = 0;

    const totalHeight = ICICLE_PAD_Y * 2 + levels * ICICLE_ROW_PITCH + (maxScrollX > 0 ? 8 : 0);
    state.icicleContentHeight = totalHeight;

    const maxScrollY = Math.max(0, totalHeight - h);
    if (state.icicleScrollY > maxScrollY) state.icicleScrollY = maxScrollY;
    if (state.icicleScrollY < 0) state.icicleScrollY = 0;

    const hitRows = new Map();
    let selectedRect = null;
    const monoFont = "ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace";
    const fontMethod = "600 11px " + monoFont;
    const fontClass = "10px " + monoFont;

    // Measure monospace character width once per frame for O(1) clipping
    ctx.font = fontMethod;
    const charWMethod = ctx.measureText("M").width || 6.6;
    ctx.font = fontClass;
    const charWClass = ctx.measureText("M").width || 6.0;

    function drawNode(node, x, width) {
      if (width < 1.2 || node.visibleSubtreeSize <= 0) return;
      // Viewport horizontal culling (skip entire off-screen subtrees!)
      if (x + width < 0 || x > w) return;

      const relDepth = node.depth - baseDepth;
      const y = ICICLE_PAD_Y + relDepth * ICICLE_ROW_PITCH - state.icicleScrollY;

      // Viewport vertical culling
      if (y > h) return;

      if (y + ICICLE_ROW_H >= 0) {
        const vState = getNodeVisualState(node);
        const gPal = pal.groups[node.groupIndex];
        const isHovered = state.hoveredNode && state.hoveredNode.id === node.id;
        const isSearchHit = state.searchQuery && state.searchMatchIds.has(node.id);
        const drawW = Math.max(width - 1.5, 1.2);

        let fillColor = gPal.t100;
        let strokeColor = gPal.t200;
        let textColor = pal.textPrimary;
        let subColor = pal.textSecondary;
        let alpha = 1;
        let lineW = 1;

        if (vState === "dimmed") {
          fillColor = gPal.t100;
          strokeColor = pal.border;
          alpha = pal.dimmedOpacity;
        } else if (vState === "selectable") {
          fillColor = isHovered ? gPal.t200 : gPal.t100;
          strokeColor = isHovered ? gPal.t300 : gPal.t200;
        } else if (vState === "selected") {
          fillColor = gPal.t200;
          strokeColor = gPal.t300;
          lineW = 1.4;
        } else if (vState === "current") {
          fillColor = gPal.t300;
          strokeColor = pal.focusRing;
          textColor = gPal.text300;
          subColor = gPal.text300;
          lineW = 2;
        }

        ctx.save();
        ctx.globalAlpha = alpha;
        roundRectPath(ctx, x, y, drawW, ICICLE_ROW_H, 4);
        ctx.fillStyle = fillColor;
        ctx.fill();

        // Left group accent stripe for non-current readable bars
        if (drawW >= 8 && vState !== "current" && x >= -3) {
          ctx.fillStyle = node.recursive ? pal.danger : (node.truncated ? pal.warn : gPal.t300);
          ctx.fillRect(x, y + 2, 3, ICICLE_ROW_H - 4);
        }

        // Border / Focus Ring
        ctx.strokeStyle = isSearchHit ? pal.warn : strokeColor;
        ctx.lineWidth = isSearchHit ? 2 : lineW;
        if (node.viaInterface && vState !== "current") {
          ctx.setLineDash([4, 2]);
        }
        ctx.stroke();
        ctx.setLineDash([]);

        // Sticky left-edge label so zoomed-in wide ancestor bars stay readable!
        const visLeft = Math.max(x, 0);
        const visRight = Math.min(x + drawW, w);
        const visW = visRight - visLeft;
        if (visW >= 38) {
          const leftPad = x < 0 ? 8 : (vState === "current" ? 6 : 8);
          const textX = visLeft + leftPad;
          const maxTextW = visRight - textX - 4;
          if (maxTextW >= 20) {
            const suffix = node.recursive ? " ↻" : (node.truncated ? " …" : "");

            ctx.fillStyle = textColor;
            ctx.font = fontMethod;
            ctx.fillText(clipMonospaceText(node.methodName + suffix, maxTextW, charWMethod), textX, y + 13);

            ctx.fillStyle = subColor;
            ctx.globalAlpha = alpha * (vState === "current" ? 0.85 : 0.9);
            ctx.font = fontClass;
            ctx.fillText(clipMonospaceText(node.simpleClass, maxTextW, charWClass), textX, y + 25);
          }
        }
        ctx.restore();

        if (state.selectedNode && node.id === state.selectedNode.id) {
          selectedRect = { x: x, x2: x + drawW };
        }

        let bucket = hitRows.get(relDepth);
        if (!bucket) {
          bucket = [];
          hitRows.set(relDepth, bucket);
        }
        bucket.push({ x: x, x2: x + drawW, node: node });
      }

      if (node.visibleDirectChildren > 0) {
        let totalChildWeight = 0;
        for (let i = 0; i < node.children.length; i++) {
          totalChildWeight += node.children[i].visibleSubtreeSize;
        }
        if (totalChildWeight > 0) {
          let cx = x;
          for (let i = 0; i < node.children.length; i++) {
            const ch = node.children[i];
            if (ch.visibleSubtreeSize <= 0) continue;
            const cw = (ch.visibleSubtreeSize / totalChildWeight) * width;
            if (cx + cw >= 0 && cx <= w) {
              drawNode(ch, cx, cw);
            }
            cx += cw;
          }
        }
      }
    }

    drawNode(zoomNode, ICICLE_PAD_X - state.icicleScrollX, zoomedRootW);
    state.icicleHitRows = hitRows;
    state.lastSelectedRect = selectedRect;

    // Subtle vertical scrollbar indicator if content overflows vertically
    if (totalHeight > h) {
      const trackH = h - (maxScrollX > 0 ? 18 : 12);
      const thumbH = Math.max(24, (h / totalHeight) * trackH);
      const thumbY = 6 + (state.icicleScrollY / (totalHeight - h)) * (trackH - thumbH);
      ctx.fillStyle = pal.borderStrong;
      roundRectPath(ctx, w - 6, thumbY, 4, thumbH, 2);
      ctx.fill();
    }

    // Subtle horizontal scrollbar indicator if zoomed horizontally
    if (maxScrollX > 0) {
      const trackW = w - (totalHeight > h ? 18 : 12);
      const thumbW = Math.max(28, (baseRootW / zoomedRootW) * trackW);
      const thumbX = 6 + (state.icicleScrollX / maxScrollX) * (trackW - thumbW);
      ctx.fillStyle = pal.borderStrong;
      roundRectPath(ctx, thumbX, h - 6, thumbW, 4, 2);
      ctx.fill();
    }
  }

  function hitTestIcicle(mx, my) {
    const contentY = my + state.icicleScrollY - ICICLE_PAD_Y;
    if (contentY < 0) return null;
    const relDepth = Math.floor(contentY / ICICLE_ROW_PITCH);
    const offsetInRow = contentY - relDepth * ICICLE_ROW_PITCH;
    if (offsetInRow > ICICLE_ROW_H) return null;

    const bucket = state.icicleHitRows.get(relDepth);
    if (!bucket || bucket.length === 0) return null;

    // Binary search by sorted x coordinate within the row
    let lo = 0;
    let hi = bucket.length - 1;
    while (lo <= hi) {
      const mid = (lo + hi) >> 1;
      const r = bucket[mid];
      if (mx < r.x) {
        hi = mid - 1;
      } else if (mx > r.x2) {
        lo = mid + 1;
      } else {
        return r.node;
      }
    }
    return null;
  }

  function showTooltip(node, clientX, clientY) {
    if (!node) {
      dom.tooltip.classList.add("hidden");
      return;
    }
    const wrapRect = dom.canvasWrap.getBoundingClientRect();
    const linesText = node.callMethodLines.length > 0
      ? "L" + node.callMethodLines.slice(0, 6).join(", ") + (node.callMethodLines.length > 6 ? " …" : "")
      : "-";
    const flags = [];
    if (node.recursive) flags.push("recursive");
    if (node.truncated) flags.push("truncated");
    if (node.viaInterface) flags.push("via " + extractSimpleClass(node.viaInterface));

    dom.tooltip.innerHTML = "";
    const title = document.createElement("div");
    title.className = "tooltip-title mono";
    title.textContent = node.simpleClass + "." + node.methodName + "()";
    dom.tooltip.appendChild(title);

    const meta1 = document.createElement("div");
    meta1.className = "tooltip-meta mono";
    meta1.textContent = node.className;
    dom.tooltip.appendChild(meta1);

    const meta2 = document.createElement("div");
    meta2.className = "tooltip-meta";
    meta2.textContent = "Depth " + node.depth + " · 하위 " + Math.max(0, node.visibleSubtreeSize - 1) + "개 · " + linesText +
      (flags.length ? " · [" + flags.join(", ") + "]" : "");
    dom.tooltip.appendChild(meta2);

    const hint = document.createElement("div");
    hint.className = "tooltip-meta";
    hint.style.marginTop = "3px";
    hint.style.opacity = "0.75";
    hint.textContent = "클릭: 선택 · 더블클릭: 서브트리 줌인";
    dom.tooltip.appendChild(hint);

    dom.tooltip.classList.remove("hidden");

    const tipW = dom.tooltip.offsetWidth;
    const tipH = dom.tooltip.offsetHeight;
    let left = clientX - wrapRect.left + 12;
    let top = clientY - wrapRect.top + 12;
    if (left + tipW > wrapRect.width - 8) left = Math.max(8, clientX - wrapRect.left - tipW - 12);
    if (top + tipH > wrapRect.height - 8) top = Math.max(8, clientY - wrapRect.top - tipH - 12);

    dom.tooltip.style.left = left + "px";
    dom.tooltip.style.top = top + "px";
  }

  /* --------------------------------------------------------------------------
     Bottom Left Pane: Call Hierarchy Tree
     -------------------------------------------------------------------------- */
  function shouldRenderTreeNode(node) {
    if (isHiddenByMethodFilter(node)) return false;
    if (state.focusOnly && state.selectedNode) {
      if (node.id !== state.selectedNode.id &&
          !state.ancestorIds.has(node.id) &&
          !state.descendantIds.has(node.id)) {
        return false;
      }
    }
    if (state.searchQuery) {
      if (!state.searchMatchIds.has(node.id) && !state.searchAncestorIds.has(node.id)) {
        return false;
      }
    }
    return true;
  }

  function renderTree() {
    if (!state.root) return;
    const frag = document.createDocumentFragment();
    let visibleCount = 0;

    function buildRow(node) {
      if (!shouldRenderTreeNode(node)) return;
      visibleCount++;

      const hasChildren = node.visibleDirectChildren > 0;
      const isExpanded = state.expandedIds.has(node.id) || (Boolean(state.searchQuery) && state.searchAncestorIds.has(node.id));
      const vState = getNodeVisualState(node);
      const gIdx = node.groupIndex;

      const row = document.createElement("div");
      row.className = "tree-row" + (state.searchQuery && state.searchMatchIds.has(node.id) ? " search-hit" : "");
      row.setAttribute("role", "treeitem");
      row.setAttribute("data-node-id", String(node.id));
      row.setAttribute("data-state", vState);
      row.style.paddingLeft = (8 + node.depth * 18) + "px";
      row.style.setProperty("--row-100", "var(--g" + gIdx + "-100)");
      row.style.setProperty("--row-200", "var(--g" + gIdx + "-200)");
      row.style.setProperty("--row-300", "var(--g" + gIdx + "-300)");
      row.style.setProperty("--row-text-300", "var(--g" + gIdx + "-text-300)");

      // Expand/collapse toggle (handled via event delegation on treeContainer)
      const toggle = document.createElement("button");
      toggle.type = "button";
      toggle.className = "tree-toggle" + (hasChildren ? "" : " leaf");
      toggle.title = isExpanded ? "접기" : "펼치기";
      toggle.appendChild(createIconSvg(isExpanded ? "icon-chevron-down" : "icon-chevron-right"));
      row.appendChild(toggle);

      // Group color accent bar
      const bar = document.createElement("span");
      bar.className = "tree-bar";
      bar.style.background = "var(--g" + gIdx + "-300)";
      row.appendChild(bar);

      // Class & Method label
      const labelWrap = document.createElement("span");
      labelWrap.className = "tree-label mono";

      const clsSpan = document.createElement("span");
      clsSpan.className = "tree-class";
      clsSpan.textContent = node.simpleClass + ".";
      clsSpan.title = node.className;
      labelWrap.appendChild(clsSpan);

      const mSpan = document.createElement("span");
      mSpan.className = "tree-method";
      mSpan.textContent = node.methodName + "()";
      labelWrap.appendChild(mSpan);
      row.appendChild(labelWrap);

      // Status badges
      const badges = document.createElement("span");
      badges.className = "tree-badges";
      if (node.recursive) {
        const b = document.createElement("span");
        b.className = "mini-badge badge-recursive";
        b.appendChild(createIconSvg("icon-loop"));
        b.appendChild(document.createTextNode("재귀"));
        badges.appendChild(b);
      }
      if (node.truncated) {
        const b = document.createElement("span");
        b.className = "mini-badge badge-truncated";
        b.appendChild(createIconSvg("icon-more"));
        b.appendChild(document.createTextNode("절단"));
        badges.appendChild(b);
      }
      if (node.viaInterface) {
        const b = document.createElement("span");
        b.className = "mini-badge badge-interface";
        b.title = "Via " + node.viaInterface;
        b.appendChild(createIconSvg("icon-interface"));
        b.appendChild(document.createTextNode("IF"));
        badges.appendChild(b);
      }
      if (badges.childNodes.length > 0) {
        row.appendChild(badges);
      }

      // Line summary
      if (node.callMethodLines.length > 0) {
        const linesSpan = document.createElement("span");
        linesSpan.className = "tree-lines mono";
        const first = node.callMethodLines[0];
        const extra = node.callMethodLines.length > 1 ? " +" + (node.callMethodLines.length - 1) : "";
        linesSpan.textContent = "L" + first + extra;
        linesSpan.title = "Lines: " + node.callMethodLines.join(", ");
        row.appendChild(linesSpan);
      }

      frag.appendChild(row);

      if (hasChildren && isExpanded) {
        for (let i = 0; i < node.children.length; i++) {
          buildRow(node.children[i]);
        }
      }
    }

    buildRow(state.root);
    dom.treeContainer.innerHTML = "";
    dom.treeContainer.appendChild(frag);
    dom.treeCount.textContent = "(" + visibleCount.toLocaleString() + " / " + state.visibleNodeCount.toLocaleString() + ")";
  }

  function updateTreeVisualStates() {
    if (!state.root) return;
    const rows = dom.treeContainer.children;
    for (let i = 0; i < rows.length; i++) {
      const row = rows[i];
      const id = Number(row.getAttribute("data-node-id"));
      const node = state.nodeById.get(id);
      if (!node) continue;
      const nextState = getNodeVisualState(node);
      if (row.getAttribute("data-state") !== nextState) {
        row.setAttribute("data-state", nextState);
      }
    }
  }

  /* --------------------------------------------------------------------------
     Bottom Right Pane: Inspector & Call Stack (Root -> Current)
     -------------------------------------------------------------------------- */
  function renderInspector() {
    const node = state.selectedNode || state.root;
    if (!node || !state.paletteCache) return;

    const gIdx = node.groupIndex;
    const gPal = state.paletteCache.groups[gIdx];

    dom.detailPkgBadge.textContent = node.packageGroup;
    dom.detailPkgBadge.style.background = gPal.t300;
    dom.detailPkgBadge.style.color = gPal.text300;

    dom.detailMethod.textContent = node.isRoot ? node.signature : node.methodName + "()";
    dom.detailClass.textContent = node.className;
    dom.detailCaller.textContent = node.isRoot
      ? "(Entry Root" + (node.filePath ? " · " + node.filePath : "") + ")"
      : node.fromClass + "." + node.fromMethod + "()";

    // Call lines chips
    dom.detailLines.innerHTML = "";
    if (node.callMethodLines.length === 0) {
      const empty = document.createElement("span");
      empty.className = "line-chip";
      empty.textContent = "-";
      dom.detailLines.appendChild(empty);
    } else {
      for (let i = 0; i < node.callMethodLines.length; i++) {
        const chip = document.createElement("span");
        chip.className = "line-chip mono";
        chip.textContent = "L" + node.callMethodLines[i];
        dom.detailLines.appendChild(chip);
      }
    }

    // Via interface
    if (node.viaInterface) {
      dom.detailViaLabel.classList.remove("hidden");
      dom.detailVia.classList.remove("hidden");
      dom.detailVia.textContent = node.viaInterface;
    } else {
      dom.detailViaLabel.classList.add("hidden");
      dom.detailVia.classList.add("hidden");
    }

    dom.detailSubtree.textContent =
      "직접 호출 " + node.visibleDirectChildren + "개 · 전체 하위 " + Math.max(0, node.visibleSubtreeSize - 1) + "개 (Depth " + node.depth + ")";

    // Flags
    dom.detailFlags.innerHTML = "";
    if (node.recursive) {
      const b = document.createElement("span");
      b.className = "mini-badge badge-recursive";
      b.appendChild(createIconSvg("icon-loop"));
      b.appendChild(document.createTextNode("순환 호출(recursive)로 하위 탐색 중단"));
      dom.detailFlags.appendChild(b);
    }
    if (node.truncated) {
      const b = document.createElement("span");
      b.className = "mini-badge badge-truncated";
      b.appendChild(createIconSvg("icon-more"));
      b.appendChild(document.createTextNode("최대 깊이(truncated) 도달"));
      dom.detailFlags.appendChild(b);
    }

    // Call stack list (Root -> Current)
    const path = getPathToNode(node);
    dom.stackDepthLabel.textContent = path.length + " steps";
    dom.callStackList.innerHTML = "";

    for (let i = 0; i < path.length; i++) {
      const pNode = path[i];
      const isLast = i === path.length - 1;
      const li = document.createElement("li");
      li.className = "stack-item " + (isLast ? "is-current" : "is-ancestor");
      li.style.setProperty("--row-200", "var(--g" + pNode.groupIndex + "-200)");
      li.style.setProperty("--row-300", "var(--g" + pNode.groupIndex + "-300)");
      li.style.setProperty("--row-text-300", "var(--g" + pNode.groupIndex + "-text-300)");

      const step = document.createElement("span");
      step.className = "stack-step";
      step.textContent = String(i + 1);
      li.appendChild(step);

      const textWrap = document.createElement("div");
      textWrap.className = "stack-text";

      const main = document.createElement("div");
      main.className = "stack-main mono";
      main.textContent = pNode.simpleClass + "." + pNode.methodName + "()";
      textWrap.appendChild(main);

      const sub = document.createElement("div");
      sub.className = "stack-sub mono";
      const lineStr = pNode.callMethodLines.length > 0
        ? " · L" + pNode.callMethodLines.slice(0, 4).join(",") + (pNode.callMethodLines.length > 4 ? "…" : "")
        : "";
      sub.textContent = pNode.packageName + lineStr;
      textWrap.appendChild(sub);

      li.appendChild(textWrap);
      li.addEventListener("click", function () {
        selectNode(pNode, { scrollTree: true });
      });

      dom.callStackList.appendChild(li);
    }
  }

  /* --------------------------------------------------------------------------
     Copy Selected Node & Call Path (Root -> Current)
     -------------------------------------------------------------------------- */
  function copyTextToClipboard(text, message) {
    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard.writeText(text).then(function () {
        showToast(message);
      }).catch(function () {
        fallbackCopyText(text, message);
      });
    } else {
      fallbackCopyText(text, message);
    }
  }

  function fallbackCopyText(text, message) {
    const ta = document.createElement("textarea");
    ta.value = text;
    ta.style.position = "fixed";
    ta.style.opacity = "0";
    document.body.appendChild(ta);
    ta.select();
    try {
      document.execCommand("copy");
      showToast(message);
    } catch (e) {
      showToast("클립보드 복사에 실패했습니다.");
    }
    document.body.removeChild(ta);
  }

  function formatNodeCopyLine(n) {
    const cls = state.copyIncludePackage ? n.className : n.simpleClass;
    const lines = n.callMethodLines.length > 0
      ? " [L" + n.callMethodLines.join(", ") + "]"
      : "";
    const viaName = n.viaInterface
      ? (state.copyIncludePackage ? n.viaInterface : extractSimpleClass(n.viaInterface))
      : "";
    const via = viaName ? " (via " + viaName + ")" : "";
    const flag = n.recursive ? " [recursive]" : (n.truncated ? " [truncated]" : "");
    return cls + "." + n.methodName + lines + via + flag;
  }

  function buildCurrentNodeText(node) {
    return formatNodeCopyLine(node);
  }

  function buildAncestorsText(node) {
    const path = getPathToNode(node);
    return path.map(function (n, idx) {
      const prefix = idx === 0 ? "" : "  ".repeat(idx) + "-> ";
      return prefix + formatNodeCopyLine(n);
    }).join("\n");
  }

  function buildDescendantsText(node) {
    const lines = [];
    function walk(cur, depth) {
      if (depth > 0 && isHiddenByMethodFilter(cur)) return;
      const prefix = depth === 0 ? "" : "  ".repeat(depth) + "-> ";
      lines.push(prefix + formatNodeCopyLine(cur));
      for (let i = 0; i < cur.children.length; i++) {
        walk(cur.children[i], depth + 1);
      }
    }
    walk(node, 0);
    return lines.join("\n");
  }

  function showToast(msg) {
    dom.toast.textContent = msg;
    dom.toast.classList.remove("hidden");
    if (state.toastTimer) clearTimeout(state.toastTimer);
    state.toastTimer = setTimeout(function () {
      dom.toast.classList.add("hidden");
    }, 2200);
  }

  /* --------------------------------------------------------------------------
     Search Filtering
     -------------------------------------------------------------------------- */
  function applySearch(rawQuery) {
    const q = (rawQuery || "").trim().toLowerCase();
    state.searchQuery = q;
    state.searchMatchIds = new Set();
    state.searchAncestorIds = new Set();

    dom.searchClear.classList.toggle("hidden", !q);
    if (!q || !state.root) {
      dom.searchCount.classList.add("hidden");
      renderIcicle();
      renderTree();
      return;
    }

    for (let i = 0; i < state.allNodes.length; i++) {
      const n = state.allNodes[i];
      if (isNodeOrAncestorHidden(n)) continue;
      if (n.searchText.indexOf(q) >= 0) {
        state.searchMatchIds.add(n.id);
        let p = n.parent;
        while (p) {
          state.searchAncestorIds.add(p.id);
          p = p.parent;
        }
      }
    }

    dom.searchCount.textContent = state.searchMatchIds.size + "건";
    dom.searchCount.classList.remove("hidden");
    renderIcicle();
    renderTree();
  }

  /* --------------------------------------------------------------------------
     File Import (File Input + Drag & Drop)
     -------------------------------------------------------------------------- */
  function handleFileObject(file) {
    if (!file) return;
    const reader = new FileReader();
    reader.onload = function (ev) {
      try {
        const parsed = JSON.parse(String(ev.target.result));
        loadJsonData(parsed, file.name);
      } catch (err) {
        showToast("JSON 파싱 오류: " + err.message);
      }
    };
    reader.onerror = function () {
      showToast("파일 읽기에 실패했습니다.");
    };
    reader.readAsText(file, "UTF-8");
  }

  /* --------------------------------------------------------------------------
     Split-Pane Resizers
     -------------------------------------------------------------------------- */
  function setupResizers() {
    // Horizontal resizer (Icicle vs Bottom)
    dom.resizerH.addEventListener("mousedown", function (ev) {
      ev.preventDefault();
      dom.resizerH.classList.add("dragging");
      const wbRect = dom.workbench.getBoundingClientRect();

      function onMove(e) {
        const nextH = Math.max(140, Math.min(wbRect.height - 180, e.clientY - wbRect.top));
        dom.iciclePane.style.height = nextH + "px";
        scheduleIcicleRender();
      }
      function onUp() {
        dom.resizerH.classList.remove("dragging");
        window.removeEventListener("mousemove", onMove);
        window.removeEventListener("mouseup", onUp);
      }
      window.addEventListener("mousemove", onMove);
      window.addEventListener("mouseup", onUp);
    });

    // Vertical resizer (Tree vs Inspector)
    dom.resizerV.addEventListener("mousedown", function (ev) {
      ev.preventDefault();
      dom.resizerV.classList.add("dragging");
      const bottomRect = dom.splitBottom.getBoundingClientRect();

      function onMove(e) {
        const nextW = Math.max(220, Math.min(bottomRect.width - 260, e.clientX - bottomRect.left));
        dom.treePane.style.width = nextW + "px";
      }
      function onUp() {
        dom.resizerV.classList.remove("dragging");
        window.removeEventListener("mousemove", onMove);
        window.removeEventListener("mouseup", onUp);
      }
      window.addEventListener("mousemove", onMove);
      window.addEventListener("mouseup", onUp);
    });
  }

  function renderAll() {
    renderIcicle();
    renderTree();
    renderInspector();
  }

  /* --------------------------------------------------------------------------
     Event Wiring
     -------------------------------------------------------------------------- */
  function bindEvents() {
    dom.fileInput.addEventListener("change", function () {
      if (dom.fileInput.files && dom.fileInput.files[0]) {
        handleFileObject(dom.fileInput.files[0]);
        dom.fileInput.value = "";
      }
    });

    // Global Drag & Drop
    let dragCounter = 0;
    window.addEventListener("dragenter", function (ev) {
      ev.preventDefault();
      dragCounter++;
      dom.dropOverlay.classList.remove("hidden");
    });
    window.addEventListener("dragover", function (ev) {
      ev.preventDefault();
    });
    window.addEventListener("dragleave", function () {
      dragCounter = Math.max(0, dragCounter - 1);
      if (dragCounter === 0) dom.dropOverlay.classList.add("hidden");
    });
    window.addEventListener("drop", function (ev) {
      ev.preventDefault();
      dragCounter = 0;
      dom.dropOverlay.classList.add("hidden");
      if (ev.dataTransfer && ev.dataTransfer.files && ev.dataTransfer.files[0]) {
        handleFileObject(ev.dataTransfer.files[0]);
      }
    });

    // Theme toggle
    dom.btnTheme.addEventListener("click", function () {
      const cur = document.documentElement.getAttribute("data-theme") || "dark";
      applyTheme(cur === "dark" ? "light" : "dark");
    });

    // get / set method hide toggles (inside method combobox)
    dom.btnHideGet.addEventListener("click", function () {
      if (!state.root) return;
      state.hideGet = !state.hideGet;
      recomputeMethodAvailability();
      updateComboTrigger("method");
      if (state.openCombo === "method") renderComboList("method");
      applyMethodFilters();
      showToast(state.hideGet ? "get 메소드를 숨겼습니다." : "get 메소드를 다시 표시합니다.");
    });

    dom.btnHideSet.addEventListener("click", function () {
      if (!state.root) return;
      state.hideSet = !state.hideSet;
      recomputeMethodAvailability();
      updateComboTrigger("method");
      if (state.openCombo === "method") renderComboList("method");
      applyMethodFilters();
      showToast(state.hideSet ? "set 메소드를 숨겼습니다." : "set 메소드를 다시 표시합니다.");
    });

    // Expand / Collapse / Reset
    dom.btnExpandAll.addEventListener("click", function () {
      if (!state.root) return;
      for (let i = 0; i < state.allNodes.length; i++) {
        if (state.allNodes[i].children.length > 0) {
          state.expandedIds.add(state.allNodes[i].id);
        }
      }
      renderTree();
    });

    dom.btnCollapseAll.addEventListener("click", function () {
      if (!state.root) return;
      state.expandedIds.clear();
      state.expandedIds.add(state.root.id);
      renderTree();
    });

    dom.btnReset.addEventListener("click", function () {
      if (!state.root) return;
      state.activePackage = null;
      state.hideGet = false;
      state.hideSet = false;
      state.excludedClasses.clear();
      state.excludedMethods.clear();
      state.classComboQuery = "";
      state.methodComboQuery = "";
      dom.searchComboClass.value = "";
      dom.searchComboMethod.value = "";
      dom.clearComboClass.classList.add("hidden");
      dom.clearComboMethod.classList.add("hidden");
      closeAllCombos();
      state.focusOnly = false;
      dom.chkFocusOnly.checked = false;
      updateMethodFilterButtons();
      recomputeMethodAvailability();
      updateComboTriggers();
      recomputeVisibleMetrics();
      updateIcicleFilterUi();
      dom.searchInput.value = "";
      applySearch("");
      setZoomRoot(state.root);
      selectNode(state.root, { scrollTree: true });
      renderPackageLegend();
    });

    // Searchable Checkbox Comboboxes (Class & Method Lists)
    function bindCombo(kind) {
      const m = getComboMeta(kind);
      m.btn.addEventListener("click", function (ev) {
        ev.stopPropagation();
        toggleCombo(kind);
      });
      m.panel.addEventListener("click", function (ev) {
        ev.stopPropagation();
      });
      m.searchInput.addEventListener("input", function () {
        const val = m.searchInput.value;
        if (kind === "class") {
          state.classComboQuery = val;
        } else {
          state.methodComboQuery = val;
        }
        m.clearBtn.classList.toggle("hidden", !val.trim());
        renderComboList(kind);
      });
      m.clearBtn.addEventListener("click", function () {
        m.searchInput.value = "";
        if (kind === "class") {
          state.classComboQuery = "";
        } else {
          state.methodComboQuery = "";
        }
        m.clearBtn.classList.add("hidden");
        renderComboList(kind);
        m.searchInput.focus();
      });
      m.selectAllBtn.addEventListener("click", function () {
        batchSetComboItems(kind, true);
      });
      m.clearAllBtn.addEventListener("click", function () {
        batchSetComboItems(kind, false);
      });
      m.listEl.addEventListener("change", function (ev) {
        const cb = ev.target;
        if (!cb || cb.tagName !== "INPUT" || cb.type !== "checkbox") return;
        const key = cb.getAttribute("data-key");
        if (!key) return;
        const excluded = kind === "class" ? state.excludedClasses : state.excludedMethods;
        if (cb.checked) {
          excluded.delete(key);
        } else {
          excluded.add(key);
        }
        if (kind === "class") {
          recomputeMethodAvailability();
          updateComboTrigger("method");
        }
        updateComboTrigger(kind);
        applyMethodFilters();
      });
    }
    bindCombo("class");
    bindCombo("method");

    document.addEventListener("click", function () {
      if (state.openCombo) closeAllCombos();
    });

    dom.btnZoomReset.addEventListener("click", function () {
      setZoomRoot(state.root);
    });

    dom.chkFocusOnly.addEventListener("change", function () {
      state.focusOnly = dom.chkFocusOnly.checked;
      renderTree();
    });

    // Delegated Tree Container Interactions (2 listeners total instead of 3 per row)
    dom.treeContainer.addEventListener("click", function (ev) {
      if (!state.root) return;
      const toggleBtn = ev.target.closest(".tree-toggle");
      const row = ev.target.closest(".tree-row");
      if (!row) return;
      const node = state.nodeById.get(Number(row.getAttribute("data-node-id")));
      if (!node) return;

      if (toggleBtn && !toggleBtn.classList.contains("leaf")) {
        if (state.expandedIds.has(node.id)) {
          state.expandedIds.delete(node.id);
        } else {
          state.expandedIds.add(node.id);
        }
        renderTree();
        return;
      }
      selectNode(node, { scrollTree: false });
    });

    dom.treeContainer.addEventListener("dblclick", function (ev) {
      if (!state.root) return;
      if (ev.target.closest(".tree-toggle")) return;
      const row = ev.target.closest(".tree-row");
      if (!row) return;
      const node = state.nodeById.get(Number(row.getAttribute("data-node-id")));
      if (!node) return;

      if (node.visibleDirectChildren > 0) {
        if (state.expandedIds.has(node.id)) {
          state.expandedIds.delete(node.id);
        } else {
          state.expandedIds.add(node.id);
        }
        renderTree();
      }
      setZoomRoot(node);
    });

    // Search (debounced 120ms for smooth typing on large trees)
    dom.searchInput.addEventListener("input", function () {
      const val = dom.searchInput.value;
      dom.searchClear.classList.toggle("hidden", !val.trim());
      if (state.searchDebounceId) clearTimeout(state.searchDebounceId);
      state.searchDebounceId = setTimeout(function () {
        state.searchDebounceId = 0;
        applySearch(val);
      }, 120);
    });
    dom.searchClear.addEventListener("click", function () {
      if (state.searchDebounceId) {
        clearTimeout(state.searchDebounceId);
        state.searchDebounceId = 0;
      }
      dom.searchInput.value = "";
      applySearch("");
      dom.searchInput.focus();
    });

    // Copy package include/exclude toggle & Copy buttons (현재노드 / 상위노드 / 하위노드)
    dom.btnCopyPkg.addEventListener("click", function () {
      state.copyIncludePackage = !state.copyIncludePackage;
      dom.btnCopyPkg.setAttribute("aria-pressed", String(state.copyIncludePackage));
      dom.copyPkgLabel.textContent = state.copyIncludePackage ? "패키지 포함" : "패키지 제외";
      showToast(state.copyIncludePackage ? "복사 시 패키지명을 포함합니다." : "복사 시 패키지명을 제외합니다.");
    });

    dom.btnCopyCurrent.addEventListener("click", function () {
      const target = state.selectedNode || state.root;
      if (!target) return;
      copyTextToClipboard(buildCurrentNodeText(target), "현재노드를 복사했습니다.");
    });

    dom.btnCopyAncestors.addEventListener("click", function () {
      const target = state.selectedNode || state.root;
      if (!target) return;
      const depthCount = getPathToNode(target).length;
      copyTextToClipboard(buildAncestorsText(target), "상위노드(" + depthCount + "개)를 복사했습니다.");
    });

    dom.btnCopyDescendants.addEventListener("click", function () {
      const target = state.selectedNode || state.root;
      if (!target) return;
      copyTextToClipboard(buildDescendantsText(target), "하위노드 전체(" + target.visibleSubtreeSize + "개)를 복사했습니다.");
    });

    // Icicle Zoom Slider & Step Buttons
    dom.icicleZoomSlider.addEventListener("input", function () {
      setIcicleZoom(sliderToZoom(dom.icicleZoomSlider.value));
    });

    dom.btnZoomIn.addEventListener("click", function () {
      setIcicleZoom(state.icicleZoom * 1.25);
    });

    dom.btnZoomOut.addEventListener("click", function () {
      setIcicleZoom(state.icicleZoom / 1.25);
    });

    dom.btnZoomLabel.addEventListener("click", function () {
      setIcicleZoom(1);
    });

    // Icicle Canvas Interactions (Hover, Drag-Pan, Click, DblClick, Wheel/Pinch Zoom)
    dom.canvas.addEventListener("mousedown", function (ev) {
      if (!state.root || ev.button !== 0) return;
      const startX = ev.clientX;
      const startY = ev.clientY;
      const initScrollX = state.icicleScrollX;
      const initScrollY = state.icicleScrollY;
      let didDrag = false;

      function onDragMove(e) {
        const dx = e.clientX - startX;
        const dy = e.clientY - startY;
        if (!didDrag && Math.hypot(dx, dy) < 5) return;

        const wrapW = dom.canvasWrap.clientWidth;
        const wrapH = dom.canvasWrap.clientHeight;
        const maxScrollX = Math.max(0, state.icicleContentWidth - wrapW);
        const maxScrollY = Math.max(0, state.icicleContentHeight - wrapH);
        if (maxScrollX <= 0 && maxScrollY <= 0) return;

        didDrag = true;
        state.isDraggingCanvas = true;
        dom.tooltip.classList.add("hidden");
        dom.canvas.style.cursor = "grabbing";
        state.icicleScrollX = Math.max(0, Math.min(maxScrollX, initScrollX - dx));
        state.icicleScrollY = Math.max(0, Math.min(maxScrollY, initScrollY - dy));
        scheduleIcicleRender();
      }

      function onDragUp() {
        window.removeEventListener("mousemove", onDragMove);
        window.removeEventListener("mouseup", onDragUp);
        if (didDrag) {
          state.isDraggingCanvas = false;
          state.suppressNextCanvasClick = true;
          dom.canvas.style.cursor = "default";
          setTimeout(function () {
            state.suppressNextCanvasClick = false;
          }, 0);
        }
      }

      window.addEventListener("mousemove", onDragMove);
      window.addEventListener("mouseup", onDragUp);
    });

    dom.canvas.addEventListener("mousemove", function (ev) {
      if (!state.root || state.isDraggingCanvas) return;
      const rect = dom.canvas.getBoundingClientRect();
      const hit = hitTestIcicle(ev.clientX - rect.left, ev.clientY - rect.top);
      const canPan = state.icicleContentWidth > dom.canvasWrap.clientWidth ||
        state.icicleContentHeight > dom.canvasWrap.clientHeight;
      dom.canvas.style.cursor = hit ? "pointer" : (canPan ? "grab" : "default");
      if (hit !== state.hoveredNode) {
        state.hoveredNode = hit;
        scheduleIcicleRender();
      }
      showTooltip(hit, ev.clientX, ev.clientY);
    });

    dom.canvas.addEventListener("mouseleave", function () {
      if (state.isDraggingCanvas) return;
      if (state.hoveredNode) {
        state.hoveredNode = null;
        scheduleIcicleRender();
      }
      dom.tooltip.classList.add("hidden");
    });

    dom.canvas.addEventListener("click", function (ev) {
      if (!state.root) return;
      if (state.suppressNextCanvasClick) {
        state.suppressNextCanvasClick = false;
        return;
      }
      const rect = dom.canvas.getBoundingClientRect();
      const hit = hitTestIcicle(ev.clientX - rect.left, ev.clientY - rect.top);
      if (hit) {
        selectNode(hit, { scrollTree: true });
      }
    });

    dom.canvas.addEventListener("dblclick", function (ev) {
      if (!state.root) return;
      const rect = dom.canvas.getBoundingClientRect();
      const hit = hitTestIcicle(ev.clientX - rect.left, ev.clientY - rect.top);
      if (hit) {
        setZoomRoot(hit);
        selectNode(hit, { scrollTree: true });
      }
    });

    dom.canvas.addEventListener("wheel", function (ev) {
      if (!state.root) return;

      // Ctrl/Cmd + Wheel or Trackpad Pinch-to-Zoom -> smooth horizontal zoom toward cursor
      if (ev.ctrlKey || ev.metaKey) {
        ev.preventDefault();
        dom.tooltip.classList.add("hidden");
        const factor = Math.exp(-ev.deltaY * 0.008);
        setIcicleZoom(state.icicleZoom * factor, ev.clientX);
        return;
      }

      const wrapW = dom.canvasWrap.clientWidth;
      const wrapH = dom.canvasWrap.clientHeight;
      const maxScrollX = Math.max(0, state.icicleContentWidth - wrapW);
      const maxScrollY = Math.max(0, state.icicleContentHeight - wrapH);

      const dx = (ev.shiftKey && ev.deltaX === 0) ? ev.deltaY : ev.deltaX;
      const dy = (ev.shiftKey && ev.deltaX === 0) ? 0 : ev.deltaY;
      let scrolled = false;

      if (maxScrollX > 0 && dx !== 0) {
        const nextX = Math.max(0, Math.min(maxScrollX, state.icicleScrollX + dx));
        if (nextX !== state.icicleScrollX) {
          state.icicleScrollX = nextX;
          scrolled = true;
        }
        ev.preventDefault();
      }
      if (maxScrollY > 0 && dy !== 0) {
        const nextY = Math.max(0, Math.min(maxScrollY, state.icicleScrollY + dy));
        if (nextY !== state.icicleScrollY) {
          state.icicleScrollY = nextY;
          scrolled = true;
        }
        ev.preventDefault();
      }
      if (scrolled) {
        dom.tooltip.classList.add("hidden");
        scheduleIcicleRender();
      }
    }, { passive: false });

    // Window resize & keyboard shortcuts
    window.addEventListener("resize", function () {
      if (state.root) scheduleIcicleRender();
    });

    window.addEventListener("keydown", function (ev) {
      if (!state.root) return;
      if ((ev.metaKey || ev.ctrlKey) && ev.key.toLowerCase() === "k") {
        ev.preventDefault();
        dom.searchInput.focus();
        dom.searchInput.select();
      } else if (ev.key === "Escape") {
        if (state.openCombo) {
          closeAllCombos();
        } else if (document.activeElement === dom.searchInput) {
          dom.searchInput.blur();
        } else if ((state.zoomRoot && state.zoomRoot.id !== state.root.id) || state.icicleZoom > 1.001) {
          setZoomRoot(state.root);
        } else {
          selectNode(state.root, { scrollTree: false });
        }
      }
    });
  }

  function bootstrap() {
    initDom();
    setupIconSprite();
    initTheme();
    setupResizers();
    bindEvents();
  }

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", bootstrap);
  } else {
    bootstrap();
  }
})();
