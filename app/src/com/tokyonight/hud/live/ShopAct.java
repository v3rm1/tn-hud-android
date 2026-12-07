package com.tokyonight.hud.live;

import android.app.Activity;
import android.os.Bundle;

/** The shopping list (search "shopping list", the shop nudges): since v319 the Kitchen app's GROCERIES page, where a
 *  ticked thing moves to the pantry and the list follows the shop's aisle order. */
public class ShopAct extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        startActivity(new android.content.Intent(this, KitchenAct.class).putExtra("page", "groceries"));
        finish();
    }
}
