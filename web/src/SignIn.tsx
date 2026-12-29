import {
  Button,
  Dialog,
  DialogActions,
  DialogContent,
  DialogHeader,
  FormField,
  FormFieldHelperText,
  FormFieldLabel,
  Input,
  Text,
} from "@salt-ds/core";
import { type FormEvent, useState } from "react";
import { signIn } from "./api";

interface Props {
  reason: string;
  suggestedName: string;
  onClose: () => void;
  onSignedIn: () => void;
}

export function SignIn({ reason, suggestedName, onClose, onSignedIn }: Props) {
  const [name, setName] = useState(suggestedName);
  const [password, setPassword] = useState("");
  const [problem, setProblem] = useState("");
  const [busy, setBusy] = useState(false);

  async function submit(event: FormEvent) {
    event.preventDefault();
    setBusy(true);
    try {
      if (await signIn(name.trim(), password)) {
        onSignedIn();
      } else {
        setProblem("That name and password don't match.");
      }
    } catch {
      setProblem("The exchange isn't answering. Try again in a moment.");
    } finally {
      setBusy(false);
    }
  }

  return (
    <Dialog open size="small" onOpenChange={(open) => !open && onClose()}>
      <form onSubmit={submit}>
        <DialogHeader header="Sign in" />
        <DialogContent>
          <div className="stack">
            <Text>{reason}</Text>
            <FormField>
              <FormFieldLabel>Name</FormFieldLabel>
              <Input
                value={name}
                inputProps={{ autoComplete: "username", onChange: (event) => setName(event.target.value) }}
              />
              <FormFieldHelperText>Use operations, or a bot such as flipper or double-dipper.</FormFieldHelperText>
            </FormField>
            <FormField validationStatus={problem ? "error" : undefined}>
              <FormFieldLabel>Password</FormFieldLabel>
              <Input
                value={password}
                inputProps={{
                  type: "password",
                  autoComplete: "current-password",
                  onChange: (event) => setPassword(event.target.value),
                }}
              />
              <FormFieldHelperText>{problem || "This is a demo, so the password for everyone is snacks."}</FormFieldHelperText>
            </FormField>
          </div>
        </DialogContent>
        <DialogActions>
          <Button type="button" appearance="bordered" onClick={onClose}>
            Cancel
          </Button>
          <Button type="submit" appearance="solid" sentiment="accented" loading={busy}>
            Sign in
          </Button>
        </DialogActions>
      </form>
    </Dialog>
  );
}
