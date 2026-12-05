from __future__ import annotations

import numpy as np


class LabelEncodedClassifier:
    """Wraps a fitted sklearn pipeline/classifier that was trained on integer labels.
    Exposes string class labels for inference compatibility.
    """

    def __init__(self, inner, classes: list[str]):
        self.inner = inner
        self.classes_ = np.array(classes)
        self._label_to_idx = {c: i for i, c in enumerate(classes)}
        self._idx_to_label = {i: c for i, c in enumerate(classes)}

    def fit(self, X, y):
        y_enc = np.array([self._label_to_idx[v] for v in y])
        self.inner.fit(X, y_enc)
        return self

    def predict(self, X):
        pred = self.inner.predict(X)
        return np.array([self._idx_to_label[int(i)] for i in pred])

    def predict_proba(self, X):
        return self.inner.predict_proba(X)

    def __getattr__(self, name):
        inner = self.__dict__.get("inner")
        if inner is None:
            raise AttributeError(name)
        return getattr(inner, name)

    def __getstate__(self):
        return self.__dict__.copy()

    def __setstate__(self, state):
        self.__dict__.update(state)
