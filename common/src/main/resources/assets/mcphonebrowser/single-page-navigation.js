(() => {
    if (window.__mcphoneSinglePageNavigation) return;
    Object.defineProperty(window, '__mcphoneSinglePageNavigation', {value: true});

    // Rinku's native OSR backend cancels popups before Java is notified.
    // Keep existing frames and normal page handlers; redirect new windows here.
    const opensWindow = target => {
        const name = (target || '').toLowerCase();
        return name && !['_self', '_top', '_parent'].includes(name)
            && (name === '_blank' || !window.frames[target]);
    };
    const baseTarget = () => document.querySelector('base[target]')?.target || '';
    const navigate = url => window.location.assign(url);
    const linkAt = event => event.composedPath().find(node =>
        (node instanceof HTMLAnchorElement || node instanceof HTMLAreaElement) && node.hasAttribute('href'));

    document.addEventListener('click', event => {
        const link = linkAt(event);
        if (!link || link.hasAttribute('download')) return;
        if (opensWindow(link.target || baseTarget())) link.target = '_self';
        if (event.ctrlKey || event.metaKey || event.shiftKey) {
            event.preventDefault();
            navigate(link.href);
        }
    }, true);
    document.addEventListener('auxclick', event => {
        const link = linkAt(event);
        if (event.button !== 1 || !link || link.hasAttribute('download') || event.defaultPrevented) return;
        event.preventDefault();
        navigate(link.href);
    });
    document.addEventListener('submit', event => {
        const form = event.target;
        if (!(form instanceof HTMLFormElement)) return;
        const submitter = event.submitter;
        const target = submitter?.getAttribute('formtarget') ?? (form.target || baseTarget());
        if (!opensWindow(target)) return;
        form.target = '_self';
        if (submitter?.hasAttribute('formtarget')) submitter.setAttribute('formtarget', '_self');
    }, true);
    const nativeOpen = window.open;
    window.open = function(url, target, features) {
        if (target && !opensWindow(target)) return nativeOpen.call(window, url, target, features);
        const destination = url == null ? '' : String(url);
        if (destination) navigate(destination);
        return window;
    };
})();
