# Model packs hosted here

`vosk-model-small-hi-0.22-onnx-int8.zip` (33 MB, SHA-256 `2fa2161228dc1036839b15b81b78c51d26d19eee8ce2c2f81d6a691347ad38b1`) is the Vosk small Hindi model by Alpha Cephei (https://alphacephei.com/vosk/models), licensed Apache 2.0, converted to the sherpa-onnx Vosk ONNX format with sherpa-onnx `scripts/vosk` at commit `bf08db5e635a17e2b16fb44fddc115a0c7b87dff` (`normalize_model_dir.py`, `export_torch.py`, `export_onnx.py`, `fix_words_txt.py`). Only the int8 acoustic model is kept. sherpa-onnx does not publish an ONNX build of this model, so the app downloads it from this folder.

On 60 sentences from the FLEURS Hindi test set its word error rate was 17.3%, against 61.7% for Whisper Small and 135% for Whisper Base (which mostly wrote Urdu script or Latin letters), at a real-time factor of 0.09 on two desktop CPU threads.
