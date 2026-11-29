package com.github.rayjeah.extradim;

import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.util.Log;

/** 控制中心磁贴：单击切换极暗模式。 */
public class ExtraDimTileService extends TileService {

    private static final String TAG = "ExtraDimTile";

    @Override
    public void onStartListening() {
        super.onStartListening();
        refresh();
    }

    @Override
    public void onTileAdded() {
        super.onTileAdded();
        refresh();
    }

    @Override
    public void onClick() {
        super.onClick();
        try {
            boolean target = !ExtraDim.isOn(this);
            Log.i(TAG, "onClick: target=" + target
                    + " granted=" + ExtraDim.hasSecurePermission(this));
            if (target) {
                ExtraDim.ensureLevel(this);
            }
            ExtraDim.setOn(this, target);
            Log.i(TAG, "onClick done: activated=" + ExtraDim.isOn(this));
        } catch (Throwable t) {
            Log.w(TAG, "切换极暗模式失败", t);
        }
        refresh();
    }

    private void refresh() {
        Tile tile = getQsTile();
        if (tile == null) {
            return;
        }
        boolean on = ExtraDim.isOn(this);
        tile.setState(on ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.setLabel(getString(R.string.tile_label));
        tile.setSubtitle(getString(on ? R.string.state_on : R.string.state_off));
        tile.updateTile();
    }
}
