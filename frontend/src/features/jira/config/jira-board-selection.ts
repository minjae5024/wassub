export interface JiraBoardSelection {
  getSelectedBoardId(): number;
}

class FixedJiraBoardSelection implements JiraBoardSelection {
  getSelectedBoardId() {
    return 1;
  }
}

const jiraBoardSelection: JiraBoardSelection = new FixedJiraBoardSelection();

export function getSelectedJiraBoardId() {
  return jiraBoardSelection.getSelectedBoardId();
}
