const SETUP_TICKET_KEY = "wassub.workspace.setup-ticket";

export const workspaceSetupStore = {
  save(setupTicket: string) {
    window.sessionStorage.setItem(SETUP_TICKET_KEY, setupTicket);
  },
  get() {
    return window.sessionStorage.getItem(SETUP_TICKET_KEY);
  },
  clear() {
    window.sessionStorage.removeItem(SETUP_TICKET_KEY);
  },
};
