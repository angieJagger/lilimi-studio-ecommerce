import account from './account.json';
import admin from './admin.json';
import common from './common.json';
import pages from './pages.json';
import shop from './shop.json';

export const pl = { ...common, ...pages, ...shop, ...account, ...admin };
