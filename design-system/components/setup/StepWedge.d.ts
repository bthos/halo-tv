export interface StepWedgeProps {
  /** Selected square, 1-9, or undefined before the user answers. */
  value?: number;
  /** Square drawing the focus ring (D-pad cursor). On a real device focus comes from the D-pad. */
  focusedSquare?: number;
  onChange?: (square: number) => void;
}
export function StepWedge(props: StepWedgeProps): JSX.Element;
/** Proposed mapping from the chosen square to --floor (1-5). Not measured on a real projector; validate before shipping. */
export function floorFromSquare(square: number): number;
